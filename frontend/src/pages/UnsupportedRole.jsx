export default function UnsupportedRole({ role }) {
  return (
    <div className="max-w-lg border border-ink bg-surface p-6">
      <p className="font-mono text-[11px] uppercase tracking-widest text-accent-red">// Access Restricted</p>
      <h1 className="mt-2 font-display text-2xl font-semibold text-ink">No access for this role</h1>
      <p className="mt-2 text-sm text-muted">
        Your account role (<span className="font-mono text-ink">{role || 'unknown'}</span>) doesn't have a dashboard in this app yet.
      </p>
    </div>
  )
}
