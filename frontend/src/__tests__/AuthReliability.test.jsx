import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, waitFor, cleanup, act } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Routes, Route, useLocation } from 'react-router-dom'
import { ToastProvider } from '../context/ToastContext'
import { AuthProvider, useAuth } from '../context/AuthContext'
import Login from '../pages/Login'
import Signup from '../pages/Signup'
import api from '../api/client'
import * as authApi from '../api/auth'
import * as usersApi from '../api/users'
import * as restaurantApi from '../api/restaurant'

vi.mock('../api/auth', async (importOriginal) => {
  const actual = await importOriginal()
  return {
    ...actual,
    login: vi.fn(),
    logout: vi.fn(),
    getMe: vi.fn(),
  }
})

vi.mock('../api/users', () => ({
  createUser: vi.fn(),
  getUserRole: vi.fn(),
}))

vi.mock('../api/restaurant', () => ({
  getRestaurantByOwner: vi.fn(),
}))

function LocationProbe() {
  const location = useLocation()
  const { isAuthenticated, user, role } = useAuth()
  return (
    <div>
      <span data-testid="path">{location.pathname}</span>
      <span data-testid="auth-flag">{String(isAuthenticated)}</span>
      <span data-testid="auth-user">{user ? user.email : 'none'}</span>
      <span data-testid="auth-role">{role ?? 'none'}</span>
    </div>
  )
}

function renderAuthApp(initialEntry = '/login') {
  return render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <ToastProvider>
        <AuthProvider>
          <LocationProbe />
          <Routes>
            <Route path="/" element={<div>Home Page</div>} />
            <Route path="/login" element={<Login />} />
            <Route path="/signup" element={<Signup />} />
            <Route path="/restaurant-dashboard" element={<div>Owner Dashboard</div>} />
          </Routes>
        </AuthProvider>
      </ToastProvider>
    </MemoryRouter>
  )
}

describe('Frontend Login & Signup Reliability Suite', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authApi.getMe.mockRejectedValue({ response: { status: 401 } })
  })

  afterEach(() => {
    cleanup()
  })

  it('VAL-06: Signup blocks mismatched passwords client-side without sending network requests', async () => {
    const user = userEvent.setup()
    renderAuthApp('/signup')

    await user.type(screen.getByLabelText('Username'), 'rounak')
    await user.type(screen.getByLabelText('Email'), 'rounak@fungry.test')
    await user.type(screen.getByLabelText('Phone number'), '9876543210')
    await user.type(screen.getByLabelText('Password'), 'StrongPass123')
    await user.type(screen.getByLabelText('Confirm password'), 'DifferentPass123')
    await user.click(screen.getByRole('button', { name: /create account/i }))

    expect(await screen.findByText('Passwords do not match')).toBeTruthy()
    expect(usersApi.createUser).not.toHaveBeenCalled()
    expect(authApi.login).not.toHaveBeenCalled()
  })

  it('CON-02 & FT-03 & FT-08: Login disables submit button during slow cold-start and re-enables cleanly after network failure', async () => {
    const user = userEvent.setup()
    let rejectLogin
    authApi.login.mockImplementation(
      () => new Promise((_, reject) => { rejectLogin = reject })
    )

    renderAuthApp('/login')

    await user.type(screen.getByLabelText('Email'), 'rounak@fungry.test')
    await user.type(screen.getByLabelText('Password'), 'StrongPass123')

    const submitBtn = screen.getByRole('button', { name: /sign in/i })
    await user.click(submitBtn)
    await user.click(submitBtn) // rapid second click while in-flight

    expect(authApi.login).toHaveBeenCalledTimes(1)
    expect(screen.getByRole('button', { name: /signing in/i }).disabled).toBe(true)

    await act(async () => {
      rejectLogin(new Error('Network Error: backend unreachable'))
    })

    expect(await screen.findByText(/network error/i)).toBeTruthy()
    expect(screen.getByRole('button', { name: /sign in/i }).disabled).toBe(false)
  })

  it('FT-07: Expired server session (401 response) clears frontend auth state and redirects to /login', async () => {
    authApi.getMe.mockResolvedValueOnce({
      id: 1,
      username: 'Rounak',
      email: 'rounak@fungry.test',
      role: 'CUSTOMER',
    })
    usersApi.getUserRole.mockResolvedValueOnce('CUSTOMER')

    renderAuthApp('/')

    await waitFor(() => {
      expect(screen.getByTestId('auth-flag').textContent).toBe('true')
    })

    // Simulate backend sleeping/restarting and returning 401 on the next Axios response
    const rejectedInterceptor = api.interceptors.response.handlers[0].rejected
    await act(async () => {
      await expect(
        rejectedInterceptor({ response: { status: 401 } })
      ).rejects.toBeDefined()
    })

    await waitFor(() => {
      expect(screen.getByTestId('auth-flag').textContent).toBe('false')
      expect(screen.getByTestId('path').textContent).toBe('/login')
    })
  })

  it('FT-04: Partial signup failure (createUser succeeds 201, auto-login drops) should redirect to /login instead of stranding user on /signup', async () => {
    const user = userEvent.setup()
    usersApi.createUser.mockResolvedValueOnce({ userId: 42, userEmail: 'partial@fungry.test' })
    authApi.login.mockRejectedValueOnce(new Error('Network timeout during auto-login'))

    renderAuthApp('/signup')

    await user.type(screen.getByLabelText('Username'), 'partialuser')
    await user.type(screen.getByLabelText('Email'), 'partial@fungry.test')
    await user.type(screen.getByLabelText('Phone number'), '9876543210')
    await user.type(screen.getByLabelText('Password'), 'StrongPass123')
    await user.type(screen.getByLabelText('Confirm password'), 'StrongPass123')
    await user.click(screen.getByRole('button', { name: /create account/i }))

    await waitFor(() => {
      expect(usersApi.createUser).toHaveBeenCalledTimes(1)
      expect(authApi.login).toHaveBeenCalledTimes(1)
    })

    // Account already exists in Postgres; keeping the user on /signup causes a 409 Conflict on retry!
    expect(screen.getByTestId('path').textContent).toBe('/login')
  })

  it('FT-05: Partial login failure (authApi.login succeeds, getUserRole fails) must NOT leave AuthContext half-authenticated with null role', async () => {
    const user = userEvent.setup()
    authApi.login.mockResolvedValueOnce({
      id: 7,
      username: 'HalfAuth',
      email: 'half@fungry.test',
      role: 'CUSTOMER',
    })
    usersApi.getUserRole.mockRejectedValueOnce(new Error('503 Service Unavailable'))

    renderAuthApp('/login')

    await user.type(screen.getByLabelText('Email'), 'half@fungry.test')
    await user.type(screen.getByLabelText('Password'), 'StrongPass123')
    await user.click(screen.getByRole('button', { name: /sign in/i }))

    await waitFor(() => {
      expect(usersApi.getUserRole).toHaveBeenCalledTimes(1)
    })

    // Auth state must remain atomic: never isAuthenticated=true while role=none
    expect(screen.getByTestId('auth-flag').textContent).toBe('false')
    expect(screen.getByTestId('auth-user').textContent).toBe('none')
    expect(screen.getByTestId('auth-role').textContent).toBe('none')
  })
})
