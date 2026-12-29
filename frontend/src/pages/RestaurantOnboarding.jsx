import { useAuth } from '../context/AuthContext'
import Card from '../components/Card'

export default function RestaurantOnboarding() {
  const { user } = useAuth()

  return (
    <div className="max-w-lg space-y-4">
      <div className="border-b border-ink pb-4">
        <p className="font-mono text-[11px] uppercase tracking-widest text-muted">// Onboarding</p>
        <h1 className="font-display text-3xl font-semibold tracking-tight text-ink">No restaurant assigned yet</h1>
        <p className="mt-1 text-sm text-muted">
          An admin needs to set up your restaurant before you can manage orders and menu items.
        </p>
      </div>

      <Card>
        <p className="text-sm text-ink">
          Signed in as <span className="font-mono font-semibold">{user?.name || user?.email}</span>.
        </p>
        <p className="mt-2 text-sm text-muted">
          Once an admin creates your restaurant and assigns you as the owner, it'll show up here automatically.
        </p>
      </Card>
    </div>
  )
}
