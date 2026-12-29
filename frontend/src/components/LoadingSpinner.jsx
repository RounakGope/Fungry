export default function LoadingSpinner({ label = 'Loading...' }) {
  return (
    <div className="flex flex-col items-center justify-center gap-3 py-16">
      <div className="flex items-center gap-1.5">
        <span className="h-2.5 w-2.5 bg-ink animate-pulse" />
        <span className="h-2.5 w-2.5 bg-accent-blue animate-pulse [animation-delay:150ms]" />
        <span className="h-2.5 w-2.5 bg-accent-red animate-pulse [animation-delay:300ms]" />
      </div>
      <span className="font-mono text-xs uppercase tracking-widest text-muted">{label}</span>
    </div>
  )
}
