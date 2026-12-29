import { useEffect, useState } from 'react'
import * as orderApi from '../api/order'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../context/ToastContext'
import {
  formatCurrency,
  formatDate,
  getErrorMessage,
  NEXT_STATUS_MAP,
  TERMINAL_STATUSES,
} from '../utils/constants'
import Badge from '../components/Badge'
import Button from '../components/Button'
import LoadingSpinner from '../components/LoadingSpinner'
import EmptyState from '../components/EmptyState'
import RestaurantOnboarding from './RestaurantOnboarding'

export default function OwnerOrders() {
  const { restaurant } = useAuth()
  const toast = useToast()
  const [orders, setOrders] = useState([])
  const [loading, setLoading] = useState(true)
  const [updatingId, setUpdatingId] = useState(null)

  const load = async () => {
    if (!restaurant?.restaurantId) return
    setLoading(true)
    try {
      const data = await orderApi.getOrdersByRestaurant(restaurant.restaurantId)
      setOrders(data)
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    load()
    const interval = setInterval(load, 15000)
    return () => clearInterval(interval)
  }, [restaurant?.restaurantId])

  const handleAdvanceStatus = async (orderId, nextStatus) => {
    setUpdatingId(orderId)
    try {
      await orderApi.updateOrderStatus(orderId, restaurant.restaurantId, nextStatus)
      toast.success(`Marked as ${nextStatus.replace(/_/g, ' ')}`)
      await load()
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setUpdatingId(null)
    }
  }

  if (!restaurant) return <RestaurantOnboarding />
  if (loading) return <LoadingSpinner label="Loading orders" />

  return (
    <div className="space-y-6">
      <div className="border-b border-ink pb-4">
        <p className="font-mono text-[11px] uppercase tracking-widest text-muted">// Fulfillment Queue</p>
        <h1 className="font-display text-3xl font-semibold tracking-tight text-ink">Order history</h1>
      </div>

      {orders.length === 0 ? (
        <EmptyState title="No orders yet" description="Orders for this restaurant will appear here." />
      ) : (
        <div className="divide-y divide-ink border border-ink bg-surface">
          {orders.map((order) => {
            const nextStatus = NEXT_STATUS_MAP[order.status]
            const isTerminal = TERMINAL_STATUSES.includes(order.status)
            const isUpdating = updatingId === order.orderId

            return (
              <div key={order.orderId} className="p-5">
                <div className="flex flex-wrap items-start justify-between gap-4">
                  <div>
                    <p className="font-mono text-sm font-semibold text-ink">ORDER #{order.orderId}</p>
                    <p className="mt-1 font-mono text-xs text-muted">{formatDate(order.createdTime)}</p>
                    {order.customerName && (
                      <p className="mt-1 text-sm text-ink">
                        {order.customerName}{order.customerMobile ? ` · ${order.customerMobile}` : ''}
                      </p>
                    )}
                    <p className="mt-2 font-mono text-sm font-bold text-ink">{formatCurrency(order.totalAmt)}</p>
                  </div>
                  <Badge status={order.status} />
                </div>

                <div className="mt-4 flex items-center gap-2 border-t border-border pt-3">
                  {isTerminal ? (
                    <span className="font-mono text-xs uppercase text-muted">
                      Terminal — {order.status.toLowerCase()}
                    </span>
                  ) : nextStatus ? (
                    <Button
                      size="sm"
                      disabled={isUpdating}
                      onClick={() => handleAdvanceStatus(order.orderId, nextStatus)}
                    >
                      {isUpdating ? 'Updating…' : `Mark as ${nextStatus.replace(/_/g, ' ')} →`}
                    </Button>
                  ) : (
                    <span className="font-mono text-xs uppercase text-muted">Awaiting confirmation</span>
                  )}
                </div>
              </div>
            )
          })}
        </div>
      )}
    </div>
  )
}
