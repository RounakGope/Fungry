import { Link, NavLink, Outlet } from 'react-router-dom'
import { useAuth } from '../context/AuthContext'
import { useCart } from '../context/CartContext'
import { ROLES } from '../utils/constants'
import EditorialArt from './EditorialArt'

const linkClass = ({ isActive }) =>
  `px-2 py-1 font-mono text-xs font-medium uppercase tracking-widest transition-colors ${
    isActive
      ? 'text-accent-red underline underline-offset-8 decoration-2'
      : 'text-ink hover:text-accent-red'
  }`

function Navbar() {
  const { role, logout, isAuthenticated } = useAuth()
  const { itemCount } = useCart()

  if (!isAuthenticated) return null

  const isOwner = role === ROLES.RESTAURANT_OWNER
  const isAdmin = role === ROLES.ADMIN
  const homePath = isOwner ? '/restaurant-dashboard' : isAdmin ? '/admin' : '/home'

  return (
    <header className="sticky top-0 z-40 w-full border-b border-ink bg-surface">
      <div className="mx-auto flex h-16 max-w-7xl items-center justify-between px-4 sm:px-8">
        <Link
          to={homePath}
          className="font-mono text-sm font-semibold tracking-tight text-ink hover:text-accent-red"
        >
          // Fungry
        </Link>

        <nav className="flex items-center gap-4 sm:gap-7">
          {isOwner ? (
            <>
              <NavLink to="/restaurant-dashboard" className={linkClass}>Dashboard</NavLink>
              <NavLink to="/owner/orders" className={linkClass}>Orders</NavLink>
            </>
          ) : isAdmin ? (
            <NavLink to="/admin" className={linkClass}>Admin</NavLink>
          ) : (
            <>
              <NavLink to="/home" className={linkClass}>Explore</NavLink>
              <NavLink to="/orders" className={linkClass}>Orders</NavLink>
              <NavLink to="/cart" className={linkClass}>
                Cart{itemCount > 0 ? ` [${itemCount}]` : ''}
              </NavLink>
            </>
          )}
          <NavLink to="/profile" className={linkClass}>
            Profile
          </NavLink>
        </nav>

        <button
          type="button"
          onClick={logout}
          className="inline-flex items-center gap-1.5 rounded-none border border-ink bg-ink px-4 py-2 font-mono text-[11px] font-medium uppercase tracking-widest text-white transition-colors hover:border-accent-red hover:bg-accent-red cursor-pointer"
        >
          Log out <span aria-hidden="true">↗</span>
        </button>
      </div>
    </header>
  )
}

export function AuthLayout({ children, mode = 'login' }) {
  return (
    <div className="min-h-screen bg-canvas px-4 py-6 sm:px-8 sm:py-10">
      <div className="mx-auto max-w-5xl border border-ink bg-surface">
        {/* Top bar matching reference */}
        <div className="flex items-center justify-between border-b border-ink px-6 py-4 sm:px-8">
          <Link to="/" className="font-mono text-sm font-semibold tracking-tight text-ink">
            // Fungry
          </Link>
          <div className="flex items-center gap-5 font-mono text-[11px] font-medium uppercase tracking-widest">
            <Link
              to="/login"
              className={mode === 'login' ? 'text-accent-red underline underline-offset-4' : 'text-ink hover:text-accent-red'}
            >
              Sign in
            </Link>
            <Link
              to="/signup"
              className={mode === 'signup' ? 'text-accent-red underline underline-offset-4' : 'text-ink hover:text-accent-red'}
            >
              Register
            </Link>
          </div>
        </div>

        {/* Main 2-column architectural split */}
        <div className="grid lg:grid-cols-12">
          <div className="flex flex-col justify-center p-6 sm:p-10 lg:col-span-7 lg:border-r lg:border-ink">
            {children}
          </div>
          <div className="hidden lg:col-span-5 lg:block">
            <EditorialArt />
          </div>
        </div>

        {/* Bottom 3-cell modular proof bar */}
        <div className="grid grid-cols-1 divide-y divide-ink border-t border-ink sm:grid-cols-3 sm:divide-x sm:divide-y-0">
          <div className="px-6 py-4">
            <p className="font-display text-lg font-bold text-ink">0% Oversell</p>
            <p className="font-mono text-[11px] uppercase tracking-wider text-muted">Row-locked inventory</p>
          </div>
          <div className="px-6 py-4">
            <p className="font-display text-lg font-bold text-ink">Idempotent</p>
            <p className="font-mono text-[11px] uppercase tracking-wider text-muted">Verified Stripe checkout</p>
          </div>
          <div className="px-6 py-4">
            <p className="font-display text-lg font-bold text-ink">Redis + PG</p>
            <p className="font-mono text-[11px] uppercase tracking-wider text-muted">Fault-tolerant cache</p>
          </div>
        </div>
      </div>
    </div>
  )
}

export default function Layout() {
  return (
    <div className="min-h-screen bg-canvas text-ink selection:bg-accent-ice selection:text-ink">
      <div className="mx-auto min-h-screen max-w-7xl border-x border-ink bg-surface">
        <Navbar />
        <main className="px-4 py-6 sm:px-8 sm:py-8">
          <Outlet />
        </main>
      </div>
    </div>
  )
}
