const variants = {
  primary: 'bg-ink text-white hover:bg-accent-red border border-ink hover:border-accent-red font-medium',
  secondary: 'bg-surface text-ink hover:bg-ink hover:text-white border border-ink font-medium',
  danger: 'bg-surface text-accent-red hover:bg-accent-red hover:text-white border border-accent-red font-medium',
  ghost: 'bg-transparent text-ink hover:bg-surface-overlay border border-transparent hover:border-border font-medium',
}

const sizes = {
  sm: 'px-3.5 py-1.5 text-xs tracking-wider uppercase min-h-9',
  md: 'px-5 py-2.5 text-xs tracking-wider uppercase min-h-11',
  lg: 'px-6 py-3 text-sm tracking-wider uppercase min-h-12',
}

export default function Button({
  children,
  variant = 'primary',
  size = 'md',
  className = '',
  disabled = false,
  type = 'button',
  ...props
}) {
  return (
    <button
      type={type}
      disabled={disabled}
      className={`inline-flex items-center justify-center gap-1.5 rounded-none transition-colors touch-manipulation cursor-pointer disabled:cursor-not-allowed disabled:opacity-45 ${variants[variant]} ${sizes[size]} ${className}`}
      {...props}
    >
      {children}
    </button>
  )
}
