import http from 'k6/http'
import { check, sleep } from 'k6'

/**
 * Fungry k6 Load & Resilience Test
 *
 * Usage (with Docker Compose running):
 *   k6 run loadtest/fungry-load.js
 *   k6 run -e BASE_URL=http://localhost:9080 loadtest/fungry-load.js
 *
 * Interview demo tip:
 *   Open Grafana (http://localhost:3000 -> Fungry -> Reliability & Performance Overview),
 *   start this script, and mid-run execute `docker compose stop redis` to watch
 *   `Redis Cache Fallback Errors` spike while HTTP 200s stay green!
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

export function setup() {
  const email = `loadtest_${Date.now()}@fungry.test`
  const password = 'LoadTestPassword123'

  const signupRes = http.post(
    `${BASE_URL}/api-v2.0/users`,
    JSON.stringify({
      userName: 'LoadTester',
      userEmail: email,
      phoneNumber: '9876543210',
      password,
    }),
    { headers: { 'Content-Type': 'application/json' } }
  )

  check(signupRes, { 'setup signup 201': (r) => r.status === 201 })
  return { email, password }
}

export default function (data) {
  // 1. Health check
  const health = http.get(`${BASE_URL}/actuator/health`)
  check(health, { 'health 200': (r) => r.status === 200 })

  // 2. Login (establishes session cookie in k6 VU cookie jar)
  const loginRes = http.post(
    `${BASE_URL}/api-v2.0/auth/login`,
    JSON.stringify({ userEmail: data.email, password: data.password }),
    { headers: { 'Content-Type': 'application/json' } }
  )
  check(loginRes, { 'login 200': (r) => r.status === 200 })

  // 3. Cached endpoints (exercises Redis @Cacheable + CacheErrorHandler fallback when Redis is stopped)
  const restaurantsRes = http.get(`${BASE_URL}/api-v2.0/restaurant/all?page=0&size=10`)
  check(restaurantsRes, { 'restaurants 200': (r) => r.status === 200 })

  const roleRes = http.get(`${BASE_URL}/api-v2.0/users/userRole`)
  check(roleRes, { 'userRole 200': (r) => r.status === 200 })

  const meRes = http.get(`${BASE_URL}/api-v2.0/auth/me`)
  check(meRes, { 'auth/me 200': (r) => r.status === 200 })

  sleep(0.5)
}
