import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import * as usersApi from '../api/users'
import * as authApi from '../api/auth'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../context/ToastContext'
import { getErrorMessage } from '../utils/constants'
import Button from '../components/Button'
import Input from '../components/Input'
import { AuthLayout } from '../components/Layout'

export default function Signup() {
  const [form, setForm] = useState({
    username: '',
    email: '',
    phone: '',
    password: '',
    confirmPassword: '',
  })
  const [loading, setLoading] = useState(false)
  const { refreshMe } = useAuth()
  const toast = useToast()
  const navigate = useNavigate()

  const handleSubmit = async (e) => {
    e.preventDefault()
    if (form.password !== form.confirmPassword) {
      toast.error('Passwords do not match')
      return
    }
    setLoading(true)
    try {
      await usersApi.createUser({
        userName: form.username,
        userEmail: form.email,
        phoneNumber: form.phone,
        password: form.password,
      })

      // Account now exists in DB — handle auto-login failure separately so the user
      // isn't stranded on /signup hitting 409 Conflict on retry.
      try {
        await authApi.login({ userEmail: form.email, password: form.password })
        await refreshMe()
        toast.success('Account created')
        navigate('/')
      } catch {
        toast.success('Account created! Please sign in to continue.')
        navigate('/login', { replace: true })
      }
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setLoading(false)
    }
  }

  return (
    <AuthLayout mode="signup">
      <div className="w-full max-w-md">
        <div className="flex items-center gap-2.5">
          <span className="text-xl leading-none text-ink" aria-hidden="true">✦</span>
          <h1 className="font-display text-3xl font-semibold tracking-tight text-ink">Create account</h1>
        </div>
        <p className="mt-2 text-sm text-muted">Join Fungry to order from local kitchens.</p>

        <form onSubmit={handleSubmit} className="mt-6 space-y-3.5">
          <Input
            label="Username"
            name="username"
            value={form.username}
            onChange={(e) => setForm({ ...form, username: e.target.value })}
            required
          />
          <Input
            label="Email"
            name="email"
            type="email"
            value={form.email}
            onChange={(e) => setForm({ ...form, email: e.target.value })}
            required
          />
          <Input
            label="Phone number"
            name="phone"
            type="tel"
            value={form.phone}
            onChange={(e) => setForm({ ...form, phone: e.target.value })}
            required
          />
          <div className="grid gap-3.5 sm:grid-cols-2">
            <Input
              label="Password"
              name="password"
              type="password"
              value={form.password}
              onChange={(e) => setForm({ ...form, password: e.target.value })}
              required
            />
            <Input
              label="Confirm password"
              name="confirmPassword"
              type="password"
              value={form.confirmPassword}
              onChange={(e) => setForm({ ...form, confirmPassword: e.target.value })}
              required
            />
          </div>
          <Button type="submit" className="mt-2 w-full" disabled={loading}>
            {loading ? 'Creating…' : 'Create account'}
          </Button>
        </form>

        <div className="mt-6 flex items-center justify-between border-t border-border pt-4 text-xs text-muted">
          <span>
            <span className="mr-1 font-bold text-accent-red">*</span>
            Already have an account?
          </span>
          <Link
            to="/login"
            className="font-mono font-semibold uppercase tracking-wider text-ink hover:text-accent-red"
          >
            Sign in ↗
          </Link>
        </div>
      </div>
    </AuthLayout>
  )
}
