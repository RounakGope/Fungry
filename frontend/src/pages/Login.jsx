import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../context/ToastContext'
import { getErrorMessage, ROLES } from '../utils/constants'
import Button from '../components/Button'
import Input from '../components/Input'
import { AuthLayout } from '../components/Layout'

export default function Login() {
  const [form, setForm] = useState({ userEmail: '', password: '' })
  const [loading, setLoading] = useState(false)
  const { login } = useAuth()
  const toast = useToast()
  const navigate = useNavigate()

  const handleSubmit = async (e) => {
    e.preventDefault()
    setLoading(true)
    try {
      const { role } = await login(form)
      toast.success('Signed in successfully')
      navigate(role === ROLES.RESTAURANT_OWNER ? '/restaurant-dashboard' : '/', { replace: true })
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setLoading(false)
    }
  }

  return (
    <AuthLayout mode="login">
      <div className="w-full max-w-md">
        <div className="flex items-center gap-2.5">
          <span className="text-xl leading-none text-ink" aria-hidden="true">✦</span>
          <h1 className="font-display text-3xl font-semibold tracking-tight text-ink">Sign in</h1>
        </div>
        <p className="mt-2 text-sm text-muted">Enter your credentials to access Fungry.</p>

        <form onSubmit={handleSubmit} className="mt-7 space-y-4">
          <Input
            label="Email"
            name="userEmail"
            value={form.userEmail}
            onChange={(e) => setForm({ ...form, userEmail: e.target.value })}
            required
            autoComplete="email"
          />
          <Input
            label="Password"
            name="password"
            type="password"
            value={form.password}
            onChange={(e) => setForm({ ...form, password: e.target.value })}
            required
            autoComplete="current-password"
          />
          <Button type="submit" className="mt-2 w-full" disabled={loading}>
            {loading ? 'Signing in…' : 'Sign in'}
          </Button>
        </form>

        <div className="mt-6 flex items-center justify-between border-t border-border pt-4 text-xs text-muted">
          <span>
            <span className="mr-1 font-bold text-accent-red">*</span>
            No account yet?
          </span>
          <Link
            to="/signup"
            className="font-mono font-semibold uppercase tracking-wider text-ink hover:text-accent-red"
          >
            Create one ↗
          </Link>
        </div>
      </div>
    </AuthLayout>
  )
}
