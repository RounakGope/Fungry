import Button from './Button'

export default function Modal({
  open,
  onClose,
  title,
  children,
  confirmLabel = 'Confirm',
  onConfirm,
  loading = false,
  variant = 'primary',
}) {
  if (!open) return null

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4">
      <div className="absolute inset-0 bg-ink/50" onClick={onClose} />
      <div className="relative w-full max-w-md rounded-none border-2 border-ink bg-surface p-6">
        <div className="mb-3 flex items-center justify-between border-b border-border pb-3">
          <h2 className="font-display text-lg font-semibold tracking-tight text-ink">{title}</h2>
          <button
            type="button"
            onClick={onClose}
            className="font-mono text-xs uppercase text-muted hover:text-ink"
            aria-label="Close modal"
          >
            [×]
          </button>
        </div>
        <div className="text-sm leading-relaxed text-muted">{children}</div>
        <div className="mt-6 flex flex-col-reverse gap-3 border-t border-border pt-4 sm:flex-row sm:justify-end">
          <Button variant="secondary" className="w-full sm:w-auto" onClick={onClose} disabled={loading}>
            Cancel
          </Button>
          <Button variant={variant} className="w-full sm:w-auto" onClick={onConfirm} disabled={loading}>
            {loading ? 'Please wait…' : confirmLabel}
          </Button>
        </div>
      </div>
    </div>
  )
}
