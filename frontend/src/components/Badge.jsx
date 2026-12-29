const statusStyles = {
  CREATED: 'bg-surface-overlay text-ink border-ink',
  PENDING: 'bg-surface-overlay text-ink border-ink',
  CONFIRMED: 'bg-ink text-white border-ink',
  PREPARING: 'bg-accent-ice text-ink border-ink',
  OUT_FOR_DELIVERY: 'bg-accent-blue text-white border-ink',
  DELIVERED: 'bg-ink text-white border-ink',
  CANCELED: 'bg-surface text-accent-red border-accent-red',
  CANCELLED: 'bg-surface text-accent-red border-accent-red',
  CUSTOMER: 'bg-surface text-ink border-ink',
  RESTAURANT_OWNER: 'bg-accent-ice text-ink border-ink',
  ADMIN: 'bg-ink text-white border-ink',
}

export default function Badge({ status, children }) {
  const label = children || status?.replace(/_/g, ' ')
  const style = statusStyles[status] || 'bg-surface-raised text-ink border-ink'

  return (
    <span
      className={`inline-flex items-center rounded-none border px-2.5 py-0.5 font-mono text-[10px] font-semibold uppercase tracking-widest ${style}`}
    >
      {label}
    </span>
  )
}
