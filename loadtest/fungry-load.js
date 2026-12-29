import http from 'k6/http'
import { check, sleep } from 'k6'

/**
 * Fungry k6 Load & Resilience Test
 *
 * Each virtual user (VU) registers & logs in once with its own unique account
 * so Spring Security's maximumSessions(1) policy doesn't evict sibling VUs.
 *
 * Live dashboards:
 *   - k6 built-in UI: $env:K6_WEB_DASHBOARD="true"; k6 run loadtest/fungry-load.js  -> http://localhost:5665
 *   - Grafana UI:     http://localhost:3000 (admin/admin) -> Fungry -> Reliability & Performance Overview
 */
const BASE_URL = __ENV.BASE_URL || 'http://localhost:9080'

export const options = {
  stages: [
    { duration: '15s', target: 10 }, // ramp up
    { duration: '30s', target: 30 }, // steady load
    { duration: '15s', target: 0 },  // ramp down
  ],
  thresholds: {
    http_req_failed: ['rate<0.01'],   // < 1% errors
    http_req_duration: ['p(95)<500'], // 95% of requests under 500ms
  },
}

const runId = Date.now()
let loggedIn = false

function ensureSession() {
  if (loggedIn) return

  const email = `loadtest_${runId}_vu${__VU}@fungry.test`
  const password = 'LoadTestPassword123'

  const signupRes = http.post(
    `${BASE_URL}/api-v2.0/users`,
    JSON.stringify({
      userName: `LoadVU${__VU}`,
      userEmail: email,
      phoneNumber: '9876543210',
      password,
    }),
    { headers: { 'Content-Type': 'application/json' } }
  )
  check(signupRes, { 'vu signup 201': (r) => r.status === 201 })

  const loginRes = http.post(
    `${BASE_URL}/api-v2.0/auth/login`,
    JSON.stringify({ userEmail: email, password }),
    { headers: { 'Content-Type': 'application/json' } }
  )
  check(loginRes, { 'vu login 200': (r) => r.status === 200 })

  if (loginRes.status === 200) {
    loggedIn = true
  }
}

export default function () {
  ensureSession()

  const health = http.get(`${BASE_URL}/actuator/health`)
  check(health, { 'health 200': (r) => r.status === 200 })

  // Cached endpoints (exercises Redis @Cacheable + CacheErrorHandler fallback when Redis is stopped)
  const restaurantsRes = http.get(`${BASE_URL}/api-v2.0/restaurant/all?page=0&size=10`)
  check(restaurantsRes, { 'restaurants 200': (r) => r.status === 200 })

  const roleRes = http.get(`${BASE_URL}/api-v2.0/users/userRole`)
  check(roleRes, { 'userRole 200': (r) => r.status === 200 })

  const meRes = http.get(`${BASE_URL}/api-v2.0/auth/me`)
  check(meRes, { 'auth/me 200': (r) => r.status === 200 })

  sleep(0.5)
}
