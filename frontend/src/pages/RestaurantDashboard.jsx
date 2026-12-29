import { useEffect, useRef, useState } from 'react'
import * as restaurantApi from '../api/restaurant'
import * as orderApi from '../api/order'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../context/ToastContext'
import { formatCurrency, getErrorMessage } from '../utils/constants'
import Badge from '../components/Badge'
import Button from '../components/Button'
import Card from '../components/Card'
import Input from '../components/Input'
import Modal from '../components/Modal'
import LoadingSpinner from '../components/LoadingSpinner'
import RestaurantOnboarding from './RestaurantOnboarding'

const FOOD_CATEGORIES = ['BREAD', 'MAIN_COURSE', 'INDIAN', 'CONTINENTAL', 'CHINESE', 'DESERT']
const FOOD_TYPES = ['VEG', 'NON_VEG']

const emptyItem = {
  foodName: '',
  price: '',
  availableQuantity: '',
  foodCategory: '',
  foodType: '',
  isAvailable: true,
}

const TABS = [
  { key: 'orders', label: 'Current orders' },
  { key: 'menu', label: 'Menu' },
  { key: 'details', label: 'Restaurant details' },
]

const ORDER_FLOW = ['PLACED', 'CONFIRMED', 'PREPARING', 'OUT_FOR_DELIVERY', 'DELIVERED']

export default function RestaurantDashboard() {
  const { restaurant, refreshRestaurant, setRestaurant } = useAuth()
  const toast = useToast()
  const fetchedRef = useRef(false)

  const [loading, setLoading] = useState(!restaurant)
  const [tab, setTab] = useState('orders')

  useEffect(() => {
    if (fetchedRef.current) return
    fetchedRef.current = true
    if (!restaurant) {
      refreshRestaurant().finally(() => setLoading(false))
    } else {
      setLoading(false)
    }
  }, [])

  if (loading) return <LoadingSpinner />
  if (!restaurant) return <RestaurantOnboarding />

  return (
    <div className="space-y-6">
      <div className="border-b border-ink pb-4">
        <p className="font-mono text-[11px] uppercase tracking-widest text-muted">// Owner Console</p>
        <h1 className="font-display text-3xl font-semibold tracking-tight text-ink">{restaurant.name}</h1>
      </div>

      <div className="flex flex-wrap border-b border-ink">
        {TABS.map((t) => (
          <button
            key={t.key}
            onClick={() => setTab(t.key)}
            className={`-mb-px border border-b-0 px-5 py-2.5 font-mono text-xs font-medium uppercase tracking-widest transition-colors cursor-pointer ${
              tab === t.key
                ? 'border-ink bg-ink text-white'
                : 'border-transparent text-muted hover:text-ink'
            }`}
          >
            {t.label}
          </button>
        ))}
      </div>

      {tab === 'orders' && <OrdersTab restaurant={restaurant} toast={toast} />}
      {tab === 'menu' && <MenuTab restaurant={restaurant} toast={toast} />}
      {tab === 'details' && (
        <DetailsTab restaurant={restaurant} setRestaurant={setRestaurant} toast={toast} />
      )}
    </div>
  )
}

function OrdersTab({ restaurant, toast }) {
  const [orders, setOrders] = useState([])
  const [loading, setLoading] = useState(true)
  const [updatingId, setUpdatingId] = useState(null)

  const loadOrders = async () => {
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
    loadOrders()
    const interval = setInterval(loadOrders, 15000)
    return () => clearInterval(interval)
  }, [restaurant.restaurantId])

  const nextStatus = (status) => {
    const idx = ORDER_FLOW.indexOf(status)
    return idx >= 0 && idx < ORDER_FLOW.length - 1 ? ORDER_FLOW[idx + 1] : null
  }

  const handleAdvance = async (order) => {
    const next = nextStatus(order.status)
    if (!next) return
    setUpdatingId(order.orderId)
    try {
      await orderApi.updateOrderStatus(order.orderId, restaurant.restaurantId, next)
      toast.success(`Order marked ${next.toLowerCase()}`)
      await loadOrders()
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setUpdatingId(null)
    }
  }

  const handleCancel = async (order) => {
    setUpdatingId(order.orderId)
    try {
      await orderApi.updateOrderStatus(order.orderId, restaurant.restaurantId, 'CANCELLED')
      toast.success('Order cancelled')
      await loadOrders()
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setUpdatingId(null)
    }
  }

  if (loading) return <LoadingSpinner />

  const active = orders.filter((o) => !['DELIVERED', 'COMPLETED', 'CANCELED', 'CANCELLED'].includes(o.status))
  const past = orders.filter((o) => ['DELIVERED', 'COMPLETED', 'CANCELED', 'CANCELLED'].includes(o.status))

  return (
    <div className="space-y-6">
      <section>
        <h2 className="mb-3 font-mono text-xs font-semibold uppercase tracking-widest text-muted">
          // Active orders ({active.length})
        </h2>
        {active.length === 0 ? (
          <Card>
            <p className="text-sm text-muted">No active orders right now.</p>
          </Card>
        ) : (
          <div className="divide-y divide-ink border border-ink bg-surface">
            {active.map((order) => (
              <div key={order.orderId} className="p-5">
                <div className="flex items-start justify-between">
                  <div>
                    <div className="flex items-center gap-2.5">
                      <p className="font-mono text-sm font-semibold text-ink">ORDER #{order.orderId}</p>
                      <Badge status={order.status} />
                    </div>
                    {order.expecetedTimeInMinutes && (
                      <p className="mt-1 font-mono text-xs text-muted">
                        ETA: {order.expecetedTimeInMinutes} mins
                      </p>
                    )}
                    <p className="mt-0.5 font-mono text-xs text-muted">
                      {new Date(order.createdTime).toLocaleTimeString()}
                    </p>
                  </div>
                  <p className="font-mono text-base font-bold text-ink">
                    {formatCurrency(order.totalAmt)}
                  </p>
                </div>

                <ul className="mt-3 space-y-1 border-t border-border pt-3 text-sm text-ink">
                  {order.orderItemDTO?.map((it) => (
                    <li key={it.orderItemId}>
                      {it.quantity}× {it.name} — <span className="font-mono">{formatCurrency(it.price)}</span>
                    </li>
                  ))}
                </ul>

                <div className="mt-4 flex gap-2">
                  {nextStatus(order.status) && (
                    <Button
                      size="sm"
                      disabled={updatingId === order.orderId}
                      onClick={() => handleAdvance(order)}
                    >
                      Mark {nextStatus(order.status).replace(/_/g, ' ').toLowerCase()} →
                    </Button>
                  )}
                  {order.status === 'PENDING' && (
                    <Button
                      size="sm"
                      variant="danger"
                      disabled={updatingId === order.orderId}
                      onClick={() => handleCancel(order)}
                    >
                      Reject
                    </Button>
                  )}
                </div>
              </div>
            ))}
          </div>
        )}
      </section>

      {past.length > 0 && (
        <section>
          <h2 className="mb-3 font-mono text-xs font-semibold uppercase tracking-widest text-muted">
            // Past orders ({past.length})
          </h2>
          <div className="divide-y divide-ink border border-ink bg-surface">
            {past.map((order) => (
              <div key={order.orderId} className="flex items-center justify-between p-4">
                <div>
                  <p className="font-mono text-sm font-semibold text-ink">ORDER #{order.orderId}</p>
                  <p className="font-mono text-xs text-muted">
                    {new Date(order.createdTime).toLocaleDateString()}
                  </p>
                </div>
                <Badge status={order.status} />
              </div>
            ))}
          </div>
        </section>
      )}
    </div>
  )
}

function MenuTab({ restaurant, toast }) {
  const [menuItems, setMenuItems] = useState([])
  const [loading, setLoading] = useState(true)
  const [itemForm, setItemForm] = useState(emptyItem)
  const [editingItemId, setEditingItemId] = useState(null)
  const [deleteItemId, setDeleteItemId] = useState(null)
  const [saving, setSaving] = useState(false)

  const loadMenu = async () => {
    try {
      const items = await restaurantApi.getMenuItems(restaurant.restaurantId, 'menuItemId', 'asc')
      setMenuItems(items)
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    loadMenu()
  }, [restaurant.restaurantId])

  const handleSaveItem = async (e) => {
    e.preventDefault()
    setSaving(true)
    const payload = {
      foodName: itemForm.foodName,
      price: Number(itemForm.price),
      availableQuantity: Number(itemForm.availableQuantity),
      foodCategory: itemForm.foodCategory,
      foodType: itemForm.foodType,
      isAvailable: itemForm.isAvailable,
    }
    try {
      if (editingItemId) {
        await restaurantApi.updateMenuItem(editingItemId, payload)
        toast.success('Item updated')
      } else {
        await restaurantApi.addMenuItem(restaurant.restaurantId, payload)
        toast.success('Item added')
      }
      setItemForm(emptyItem)
      setEditingItemId(null)
      await loadMenu()
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setSaving(false)
    }
  }

  const handleDeleteItem = async () => {
    setSaving(true)
    try {
      await restaurantApi.deleteMenuItem(restaurant.restaurantId, deleteItemId)
      toast.success('Item deleted')
      setDeleteItemId(null)
      await loadMenu()
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setSaving(false)
    }
  }

  const startEditItem = (item) => {
    setEditingItemId(item.menuItemId)
    setItemForm({
      foodName: item.foodName,
      price: String(item.price),
      availableQuantity: String(item.availableQuantity),
      foodCategory: item.foodCategory || '',
      foodType: item.foodType || '',
      isAvailable: item.isAvailable ?? true,
    })
  }

  if (loading) return <LoadingSpinner />

  return (
    <div className="space-y-6">
      <Card className="bg-surface-raised">
        <h3 className="mb-4 font-mono text-xs font-semibold uppercase tracking-widest text-ink">
          {editingItemId ? '// Edit menu item' : '// Add menu item'}
        </h3>
        <form onSubmit={handleSaveItem} className="space-y-3">
          <Input
            label="Food name"
            value={itemForm.foodName}
            onChange={(e) => setItemForm({ ...itemForm, foodName: e.target.value })}
            required
          />
          <div className="grid gap-3 sm:grid-cols-2">
            <Input
              label="Price (₹)"
              type="number"
              min="0"
              step="1"
              value={itemForm.price}
              onChange={(e) => setItemForm({ ...itemForm, price: e.target.value })}
              required
            />
            <Input
              label="Available quantity"
              type="number"
              min="0"
              value={itemForm.availableQuantity}
              onChange={(e) => setItemForm({ ...itemForm, availableQuantity: e.target.value })}
              required
            />
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block font-mono text-[11px] font-medium uppercase tracking-wider text-ink">Category</label>
              <select
                value={itemForm.foodCategory}
                onChange={(e) => setItemForm({ ...itemForm, foodCategory: e.target.value })}
                required
                className="mt-1.5 min-h-11 w-full"
              >
                <option value="" disabled>Select category</option>
                {FOOD_CATEGORIES.map((c) => (
                  <option key={c} value={c}>{c.replace('_', ' ')}</option>
                ))}
              </select>
            </div>
            <div>
              <label className="block font-mono text-[11px] font-medium uppercase tracking-wider text-ink">Type</label>
              <select
                value={itemForm.foodType}
                onChange={(e) => setItemForm({ ...itemForm, foodType: e.target.value })}
                required
                className="mt-1.5 min-h-11 w-full"
              >
                <option value="" disabled>Select type</option>
                {FOOD_TYPES.map((t) => (
                  <option key={t} value={t}>{t.replace('_', ' ')}</option>
                ))}
              </select>
            </div>
          </div>
          <label className="flex items-center gap-2 text-sm text-ink">
            <input
              type="checkbox"
              checked={itemForm.isAvailable}
              onChange={(e) => setItemForm({ ...itemForm, isAvailable: e.target.checked })}
            />
            Available
          </label>
          <div className="flex gap-2 pt-2">
            <Button type="submit" size="sm" disabled={saving}>
              {editingItemId ? 'Update' : 'Add item'}
            </Button>
            {editingItemId && (
              <Button
                type="button"
                size="sm"
                variant="secondary"
                onClick={() => {
                  setEditingItemId(null)
                  setItemForm(emptyItem)
                }}
              >
                Cancel
              </Button>
            )}
          </div>
        </form>
      </Card>

      {menuItems.length > 0 && (
        <div className="divide-y divide-ink border border-ink bg-surface">
          {menuItems.map((item) => (
            <div key={item.menuItemId} className="flex items-center justify-between p-4">
              <div>
                <div className="flex items-center gap-2">
                  <p className="font-display font-semibold text-ink">{item.foodName}</p>
                  {!item.isAvailable && (
                    <span className="border border-accent-red px-2 py-0.5 font-mono text-[10px] uppercase text-accent-red">
                      Unavailable
                    </span>
                  )}
                </div>
                <p className="mt-0.5 font-mono text-xs text-muted">
                  {item.foodCategory} · {item.foodType} · STOCK: {item.availableQuantity}
                </p>
                <p className="mt-1 font-mono text-sm font-bold text-ink">
                  {formatCurrency(item.price)}
                </p>
              </div>
              <div className="flex gap-2">
                <Button size="sm" variant="secondary" onClick={() => startEditItem(item)}>
                  Edit
                </Button>
                <Button size="sm" variant="danger" onClick={() => setDeleteItemId(item.menuItemId)}>
                  Delete
                </Button>
              </div>
            </div>
          ))}
        </div>
      )}

      <Modal
        open={!!deleteItemId}
        onClose={() => setDeleteItemId(null)}
        title="Delete menu item?"
        confirmLabel="Delete"
        variant="danger"
        loading={saving}
        onConfirm={handleDeleteItem}
      >
        This item will be removed from your menu.
      </Modal>
    </div>
  )
}

function DetailsTab({ restaurant, setRestaurant, toast }) {
  const [form, setForm] = useState({
    name: restaurant.name || '',
    description: restaurant.description || '',
    cuisine: restaurant.cuisine || '',
    addressDTO: {
      street: '',
      area: '',
      city: '',
      state: '',
      zipcode: '',
    },
  })
  const [saving, setSaving] = useState(false)

  const setAddr = (field, value) =>
    setForm((prev) => ({ ...prev, addressDTO: { ...prev.addressDTO, [field]: value } }))

  const handleSubmit = async (e) => {
    e.preventDefault()
    setSaving(true)
    try {
      const payload = {
        name: form.name,
        description: form.description,
        cuisine: form.cuisine,
        addressDTO: {
          ...form.addressDTO,
          zipcode: Number(form.addressDTO.zipcode),
        },
      }
      const updated = await restaurantApi.updateRestaurant(restaurant.restaurantId, payload)
      setRestaurant(updated)
      toast.success('Restaurant updated')
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setSaving(false)
    }
  }

  return (
    <Card className="max-w-lg">
      <form onSubmit={handleSubmit} className="space-y-3">
        <Input label="Name" value={form.name}
          onChange={(e) => setForm({ ...form, name: e.target.value })} required />
        <Input label="Cuisine" value={form.cuisine}
          onChange={(e) => setForm({ ...form, cuisine: e.target.value })} />
        <div>
          <label className="block font-mono text-[11px] font-medium uppercase tracking-wider text-ink">Description</label>
          <textarea
            value={form.description}
            onChange={(e) => setForm({ ...form, description: e.target.value })}
            rows={3}
            className="mt-1.5 w-full"
          />
        </div>

        <p className="pt-2 font-mono text-xs font-semibold uppercase tracking-widest text-muted">// Address</p>
        <Input label="Street" value={form.addressDTO.street}
          onChange={(e) => setAddr('street', e.target.value)} required />
        <Input label="Area" value={form.addressDTO.area}
          onChange={(e) => setAddr('area', e.target.value)} />
        <div className="grid grid-cols-2 gap-3">
          <Input label="City" value={form.addressDTO.city}
            onChange={(e) => setAddr('city', e.target.value)} required />
          <Input label="State" value={form.addressDTO.state}
            onChange={(e) => setAddr('state', e.target.value)} required />
        </div>
        <Input label="Zipcode" type="number" value={form.addressDTO.zipcode}
          onChange={(e) => setAddr('zipcode', e.target.value)} required />

        <Button type="submit" size="sm" disabled={saving}>Save changes</Button>
      </form>
    </Card>
  )
}
