export default function EmptyState({ title, description, action }) {
  return (
    <div className="flex flex-col items-center justify-center rounded-none border border-ink bg-surface-raised px-6 py-16 text-center">
      <div className="mb-4 flex h-11 w-11 items-center justify-center rounded-none border border-ink bg-surface font-mono text-sm font-semibold text-ink">
        //
      </div>
      <h3 className="font-display text-lg font-semibold tracking-tight text-ink">{title}</h3>
      {description && <p className="mt-1.5 max-w-sm text-sm text-muted">{description}</p>}
      {action && <div className="mt-5">{action}</div>}
    </div>
  )
}
