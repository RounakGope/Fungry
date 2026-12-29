export default function Card({ children, className = '', padding = true, ...props }) {
  return (
    <div
      className={`rounded-none border border-ink bg-surface ${padding ? 'p-5 sm:p-6' : ''} ${className}`}
      {...props}
    >
      {children}
    </div>
  )
}
