import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import * as usersApi from '../api/users'
import { useToast } from '../context/ToastContext'
import { formatCurrency, formatDate, getErrorMessage } from '../utils/constants'
import Badge from '../components/Badge'
import Button from '../components/Button'
import LoadingSpinner from '../components/LoadingSpinner'
import EmptyState from '../components/EmptyState'

export default function Orders() {
  const toast = useToast()
  const [orders, setOrders] = useState([])
  const [loading, setLoading] = useState(true)
  const [page, setPage] = useState(0)
  const [sortBy, setSortBy] = useState('createdAt')
  const [direction, setDirection] = useState('desc')
  const size = 10

  useEffect(() => {
    setLoading(true)
    usersApi.getOrderHistory({ page, size, sortBy, direction })
      .then(setOrders)
      .catch((err) => toast.error(getErrorMessage(err)))
      .finally(() => setLoading(false))
  }, [page, sortBy, direction])

  if (loading) return <LoadingSpinner label="Loading orders" />

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-4 border-b border-ink pb-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <p className="font-mono text-[11px] uppercase tracking-widest text-muted">// Ledger</p>
          <h1 className="font-display text-3xl font-semibold tracking-tight text-ink">Order history</h1>
        </div>
        <div className="flex gap-2">
          <select value={sortBy} onChange={(e) => { setSortBy(e.target.value); setPage(0) }}>
            <option value="createdAt">Sort: Date</option>
            <option value="totalAmt">Sort: Amount</option>
            <option value="status">Sort: Status</option>
          </select>
          <select value={direction} onChange={(e) => { setDirection(e.target.value); setPage(0) }}>
            <option value="desc">Newest first</option>
            <option value="asc">Oldest first</option>
          </select>
        </div>
      </div>

      {orders.length === 0 ? (
        <EmptyState title="No orders yet" description="Your order history will appear here." />
      ) : (
        <div className="divide-y divide-ink border border-ink bg-surface">
          {orders.map((order) => (
            <Link
              key={order.orderId}
              to={`/orders/${order.orderId}`}
              className="flex items-center justify-between p-5 transition-colors hover:bg-surface-raised"
            >
              <div>
                <p className="font-mono text-sm font-semibold text-ink">ORDER #{order.orderId}</p>
                {order.restaurantName && (
                  <p className="mt-0.5 font-display text-base font-medium text-ink">{order.restaurantName}</p>
                )}
                <p className="mt-1 font-mono text-xs text-muted">{formatDate(order.createdAt || order.createdTime)}</p>
              </div>
              <div className="text-right">
                <Badge status={order.status} />
                <p className="mt-2 font-mono text-sm font-bold text-ink">
                  {formatCurrency(order.totalAmt)}
                </p>
              </div>
            </Link>
          ))}
        </div>
      )}

      <div className="flex justify-center gap-3 pt-2">
        <Button
          variant="secondary"
          size="sm"
          disabled={page === 0}
          onClick={() => setPage((p) => p - 1)}
        >
          ← Previous
        </Button>
        <Button
          variant="secondary"
          size="sm"
          disabled={orders.length < size}
          onClick={() => setPage((p) => p + 1)}
        >
          Next →
        </Button>
      </div>
    </div>
  )
}
