export default function Input({
  label,
  error,
  id,
  className = '',
  ...props
}) {
  const inputId = id || props.name

  return (
    <div className="space-y-1.5">
      {label && (
        <label
          htmlFor={inputId}
          className="block font-mono text-[11px] font-medium uppercase tracking-wider text-ink"
        >
          {label}
        </label>
      )}
      <input
        id={inputId}
        className={`w-full min-h-11 rounded-none border border-ink bg-surface px-3.5 py-2.5 text-sm text-ink placeholder:text-muted/70 focus:border-accent-red focus:outline-none ${error ? 'border-accent-red' : ''} ${className}`}
        {...props}
      />
      {error && <p className="text-xs text-accent-red">{error}</p>}
    </div>
  )
}
