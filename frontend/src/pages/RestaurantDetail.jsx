import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import * as restaurantApi from '../api/restaurant'
import { useAuth } from '../context/AuthContext'
import { useCart } from '../context/CartContext'
import { useToast } from '../context/ToastContext'
import { formatCurrency, getErrorMessage } from '../utils/constants'
import Button from '../components/Button'
import LoadingSpinner from '../components/LoadingSpinner'
import EmptyState from '../components/EmptyState'

export default function RestaurantDetail() {
  const { restId } = useParams()
  const { user, isAuthenticated, isCustomer } = useAuth()
  const { addItem } = useCart()
  const toast = useToast()

  const [restaurant, setRestaurant] = useState(null)
  const [menuItems, setMenuItems] = useState([])
  const [loading, setLoading] = useState(true)
  const [sortBy, setSortBy] = useState('price')
  const [direction, setDirection] = useState('asc')
  const [rating, setRating] = useState(5)
  const [addingId, setAddingId] = useState(null)

  const load = async () => {
    setLoading(true)
    try {
      const [rest, items] = await Promise.all([
        restaurantApi.viewRestaurant(restId),
        restaurantApi.getMenuItems(restId, sortBy, direction),
      ])
      setRestaurant(rest)
      setMenuItems(items)
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    load()
  }, [restId, sortBy, direction])

  const handleAddToCart = async (itemId) => {
    if (!isAuthenticated) {
      toast.error('Sign in to add items to cart')
      return
    }
    setAddingId(itemId)
    try {
      await addItem(itemId)
      toast.success('Added to cart')
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setAddingId(null)
    }
  }

  const handleRate = async () => {
    if (!isAuthenticated || !isCustomer || !user?.id) return
    try {
      const updated = await restaurantApi.rateRestaurant(restId, rating)
      setRestaurant(updated)
      toast.success('Rating submitted')
    } catch (err) {
      toast.error(getErrorMessage(err))
    }
  }

  if (loading) return <LoadingSpinner />

  if (!restaurant) {
    return <EmptyState title="Restaurant not found" description="This restaurant may have been removed." />
  }

  return (
    <div className="space-y-8">
      <div>
        <Link
          to="/home"
          className="inline-block font-mono text-xs uppercase tracking-widest text-muted hover:text-ink"
        >
          ← Back to directory
        </Link>
      </div>

      {/* Modular restaurant header block */}
      <section className="border border-ink bg-surface">
        <div className="grid gap-6 p-6 sm:p-8 lg:grid-cols-12">
          <div className="lg:col-span-8">
            <div className="flex flex-wrap items-center gap-3">
              {restaurant.cuisine && (
                <span className="border border-ink bg-accent-ice px-2.5 py-0.5 font-mono text-[10px] font-semibold uppercase tracking-widest text-ink">
                  {restaurant.cuisine}
                </span>
              )}
              {restaurant.rating != null && (
                <span className="font-mono text-xs font-semibold text-ink">
                  ★ {Number(restaurant.rating).toFixed(1)} rating
                </span>
              )}
            </div>
            <h1 className="mt-3 font-display text-3xl font-semibold tracking-tight text-ink sm:text-4xl">
              {restaurant.name}
            </h1>
            {restaurant.description && (
              <p className="mt-3 max-w-2xl text-sm leading-relaxed text-muted">{restaurant.description}</p>
            )}
          </div>

          {isCustomer && (
            <div className="flex flex-col justify-between border-t border-border pt-4 lg:col-span-4 lg:border-l lg:border-t-0 lg:border-ink lg:pl-6 lg:pt-0">
              <p className="font-mono text-[11px] uppercase tracking-widest text-muted">// Rate kitchen</p>
              <div className="mt-3 flex items-center gap-2">
                <select
                  value={rating}
                  onChange={(e) => setRating(Number(e.target.value))}
                  aria-label="Rating"
                  className="min-h-10 flex-1"
                >
                  {[1, 2, 3, 4, 5].map((n) => (
                    <option key={n} value={n}>{n} / 5</option>
                  ))}
                </select>
                <Button size="sm" variant="secondary" onClick={handleRate}>Submit</Button>
              </div>
            </div>
          )}
        </div>
      </section>

      {/* Menu section */}
      <section>
        <div className="mb-4 flex flex-col gap-3 border-b border-ink pb-3 sm:flex-row sm:items-end sm:justify-between">
          <div>
            <p className="font-mono text-[11px] uppercase tracking-widest text-muted">// Live inventory</p>
            <h2 className="font-display text-2xl font-semibold tracking-tight text-ink">Menu</h2>
          </div>
          <div className="flex gap-2">
            <select value={sortBy} onChange={(e) => setSortBy(e.target.value)}>
              <option value="price">Sort: Price</option>
              <option value="name">Sort: Name</option>
            </select>
            <select value={direction} onChange={(e) => setDirection(e.target.value)}>
              <option value="asc">Ascending</option>
              <option value="desc">Descending</option>
            </select>
          </div>
        </div>

        {menuItems.length === 0 ? (
          <EmptyState title="No menu items" description="This restaurant hasn't added items yet." />
        ) : (
          <div className="divide-y divide-ink border border-ink bg-surface">
            {menuItems.map((item, idx) => {
              const outOfStock = !item.isAvailable || item.availableQuantity === 0
              return (
                <div
                  key={item.menuItemId}
                  className="flex flex-col justify-between gap-4 p-5 transition-colors hover:bg-surface-raised sm:flex-row sm:items-center"
                >
                  <div className="flex items-start gap-4">
                    <span className="mt-0.5 font-mono text-xs text-muted">
                      {String(idx + 1).padStart(2, '0')}
                    </span>
                    <div>
                      <div className="flex flex-wrap items-center gap-2">
                        <h3 className="font-display text-base font-semibold text-ink">{item.foodName}</h3>
                        {item.foodType && (
                          <span className="border border-border px-1.5 py-0.5 font-mono text-[10px] uppercase text-muted">
                            {item.foodType.replace('_', ' ')}
                          </span>
                        )}
                        {outOfStock && (
                          <span className="border border-accent-red px-1.5 py-0.5 font-mono text-[10px] uppercase text-accent-red">
                            Sold out
                          </span>
                        )}
                      </div>
                      <p className="mt-1 font-mono text-sm font-semibold text-ink">
                        {formatCurrency(item.price)}
                      </p>
                    </div>
                  </div>
                  {isCustomer && (
                    <Button
                      size="sm"
                      onClick={() => handleAddToCart(item.menuItemId)}
                      disabled={addingId === item.menuItemId || outOfStock}
                    >
                      {addingId === item.menuItemId ? 'Adding…' : outOfStock ? 'Unavailable' : 'Add to cart +'}
                    </Button>
                  )}
                </div>
              )
            })}
          </div>
        )}
      </section>
    </div>
  )
}
