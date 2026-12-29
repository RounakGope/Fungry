import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import * as orderApi from '../api/order'
import { useToast } from '../context/ToastContext'
import { CANCELABLE_STATUSES, formatCurrency, formatDate, getErrorMessage } from '../utils/constants'
import Badge from '../components/Badge'
import Button from '../components/Button'
import Card from '../components/Card'
import LoadingSpinner from '../components/LoadingSpinner'
import Modal from '../components/Modal'

export default function OrderDetail() {
  const { orderId } = useParams()
  const toast = useToast()

  const [order, setOrder] = useState(null)
  const [amount, setAmount] = useState(null)
  const [loading, setLoading] = useState(true)
  const [cancelOpen, setCancelOpen] = useState(false)
  const [cancelling, setCancelling] = useState(false)

  const load = async () => {
    try {
      const [orderData, orderAmount] = await Promise.all([
        orderApi.getOrderByUser(orderId),
        orderApi.getOrderAmount(orderId).catch(() => null),
      ])
      setOrder(orderData)
      setAmount(orderAmount ?? orderData.totalAmt)
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    load()
    const interval = setInterval(async () => {
      try {
        const status = await orderApi.getOrderStatus(orderId)
        setOrder((prev) => (prev ? { ...prev, status } : prev))
      } catch {
        /* polling failure is non-critical */
      }
    }, 10000)
    return () => clearInterval(interval)
  }, [orderId])

  const canCancel = order && CANCELABLE_STATUSES.includes(order.status)
  const isPaymentProcessing = order?.paymentMode === 'ONLINE' && order?.paymentStatus === 'PENDING'

  const handleCancel = async () => {
    setCancelling(true)
    try {
      await orderApi.cancelOrder(orderId)
      toast.success('Order cancelled')
      setCancelOpen(false)
      await load()
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setCancelling(false)
    }
  }

  if (loading) return <LoadingSpinner />

  if (!order) {
    return <p className="text-sm text-muted">Order not found.</p>
  }

  return (
    <div className="max-w-2xl space-y-6">
      <div>
        <Link
          to="/orders"
          className="inline-block font-mono text-xs uppercase tracking-widest text-muted hover:text-ink"
        >
          ← Back to orders
        </Link>
      </div>

      <div className="flex items-start justify-between border-b border-ink pb-4">
        <div>
          <p className="font-mono text-[11px] uppercase tracking-widest text-muted">// Receipt</p>
          <h1 className="font-display text-3xl font-semibold tracking-tight text-ink">Order #{order.orderId}</h1>
          <p className="mt-1 font-mono text-xs text-muted">{formatDate(order.createdTime)}</p>
        </div>
        <Badge status={order.status} />
      </div>

      {isPaymentProcessing && (
        <div className="border border-ink border-l-4 border-l-accent-blue bg-accent-ice/50 p-4 text-sm text-ink">
          Confirming your payment — this usually takes a few seconds. The page will update automatically.
        </div>
      )}

      <Card>
        <div className="flex justify-between text-sm">
          <span className="font-mono text-xs uppercase tracking-wider text-muted">Total</span>
          <span className="font-mono font-bold text-ink">{formatCurrency(amount)}</span>
        </div>
        {order.restaurantName && (
          <div className="mt-3 flex justify-between border-t border-border pt-3 text-sm">
            <span className="font-mono text-xs uppercase tracking-wider text-muted">Restaurant</span>
            <span className="font-medium text-ink">{order.restaurantName}</span>
          </div>
        )}
        {order.paymentMode && (
          <div className="mt-3 flex justify-between border-t border-border pt-3 text-sm">
            <span className="font-mono text-xs uppercase tracking-wider text-muted">Payment</span>
            <span className="font-mono text-xs uppercase text-ink">
              {order.paymentMode === 'CASH' ? 'Cash on delivery' : 'Paid online'}
            </span>
          </div>
        )}
      </Card>

      {order.orderItemDTO?.length > 0 && (
        <Card>
          <h2 className="mb-3 font-mono text-xs font-semibold uppercase tracking-widest text-muted">
            // Items
          </h2>
          <ul className="divide-y divide-border">
            {order.orderItemDTO.map((item, i) => (
              <li key={item.orderItemId || i} className="flex justify-between py-2.5 text-sm text-ink">
                <span>{item.name} × {item.quantity}</span>
                <span className="font-mono font-medium">{formatCurrency(item.price)}</span>
              </li>
            ))}
          </ul>
        </Card>
      )}

      {canCancel && (
        <div>
          <Button
            variant="danger"
            disabled={isPaymentProcessing}
            onClick={() => setCancelOpen(true)}
          >
            Cancel order
          </Button>
          {isPaymentProcessing && (
            <p className="mt-2 font-mono text-xs text-muted">
              * Please wait until payment is confirmed before cancelling.
            </p>
          )}
        </div>
      )}

      <Modal
        open={cancelOpen}
        onClose={() => setCancelOpen(false)}
        title="Cancel order?"
        confirmLabel="Cancel order"
        variant="danger"
        loading={cancelling}
        onConfirm={handleCancel}
      >
        This action cannot be undone.
      </Modal>
    </div>
  )
}
