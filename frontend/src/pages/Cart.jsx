import { useNavigate } from 'react-router-dom'
import { useCart } from '../context/CartContext'
import { useToast } from '../context/ToastContext'
import { formatCurrency, getErrorMessage } from '../utils/constants'
import Button from '../components/Button'
import Card from '../components/Card'
import EmptyState from '../components/EmptyState'
import LoadingSpinner from '../components/LoadingSpinner'
import Modal from '../components/Modal'
import { useState } from 'react'

export default function Cart() {
  const { cart, loading, total, increaseItem, removeItem, clear } = useCart()
  const toast = useToast()
  const navigate = useNavigate()
  const [clearOpen, setClearOpen] = useState(false)
  const [actionLoading, setActionLoading] = useState(false)

  const items = cart?.cartItemDTOS || []

  const handleIncrease = async (cartItemId) => {
    try {
      await increaseItem(cartItemId)
    } catch (err) {
      toast.error(getErrorMessage(err))
    }
  }

  const handleRemove = async (cartItemId) => {
    try {
      await removeItem(cartItemId)
      toast.success('Item removed')
    } catch (err) {
      toast.error(getErrorMessage(err))
    }
  }

  const handleClear = async () => {
    setActionLoading(true)
    try {
      await clear()
      toast.success('Cart cleared')
      setClearOpen(false)
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setActionLoading(false)
    }
  }

  if (loading) return <LoadingSpinner label="Loading cart" />

  if (items.length === 0) {
    return (
      <EmptyState
        title="Your cart is empty"
        description="Browse restaurants and add items to get started."
        action={<Button onClick={() => navigate('/')}>Browse restaurants ↗</Button>}
      />
    )
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-3 border-b border-ink pb-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <p className="font-mono text-[11px] uppercase tracking-widest text-muted">// Active order tray</p>
          <h1 className="font-display text-3xl font-semibold tracking-tight text-ink">
            Cart{cart?.restaurantName ? ` — ${cart.restaurantName}` : ''}
          </h1>
        </div>
        <Button variant="danger" size="sm" className="w-full sm:w-auto" onClick={() => setClearOpen(true)}>
          Clear cart
        </Button>
      </div>

      <div className="grid gap-6 lg:grid-cols-12">
        <div className="divide-y divide-ink border border-ink bg-surface lg:col-span-8">
          {items.map((item) => (
            <div
              key={item.cartItemId}
              className="flex flex-col gap-4 p-5 sm:flex-row sm:items-center sm:justify-between"
            >
              <div>
                <h3 className="font-display text-base font-semibold text-ink">{item.itemName}</h3>
                <p className="mt-1 font-mono text-xs uppercase tracking-wider text-muted">
                  Qty: {item.quantity}
                </p>
                {item.price != null && (
                  <p className="mt-1.5 font-mono text-sm font-semibold text-ink">
                    {formatCurrency(item.price * item.quantity)}
                  </p>
                )}
              </div>
              <div className="flex items-center gap-2">
                <Button size="sm" variant="secondary" className="flex-1 sm:flex-none" onClick={() => handleIncrease(item.cartItemId)}>
                  +1
                </Button>
                <Button size="sm" variant="danger" className="flex-1 sm:flex-none" onClick={() => handleRemove(item.cartItemId)}>
                  Remove
                </Button>
              </div>
            </div>
          ))}
        </div>

        <div className="lg:col-span-4">
          <Card className="bg-surface-raised">
            <p className="font-mono text-[11px] uppercase tracking-widest text-muted">// Summary</p>
            <div className="mt-4 flex items-center justify-between border-b border-ink pb-4">
              <span className="text-sm font-medium text-ink">Order total</span>
              <span className="font-mono text-xl font-bold text-ink">{formatCurrency(total)}</span>
            </div>
            <Button className="mt-5 w-full" onClick={() => navigate('/checkout')}>
              Proceed to checkout ↗
            </Button>
          </Card>
        </div>
      </div>

      <Modal
        open={clearOpen}
        onClose={() => setClearOpen(false)}
        title="Clear cart?"
        confirmLabel="Clear"
        variant="danger"
        loading={actionLoading}
        onConfirm={handleClear}
      >
        All items will be removed from your cart.
      </Modal>
    </div>
  )
}
