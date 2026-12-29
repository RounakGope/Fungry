import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import * as restaurantApi from '../api/restaurant'
import { getErrorMessage } from '../utils/constants'
import EditorialArt from '../components/EditorialArt'
import EmptyState from '../components/EmptyState'
import LoadingSpinner from '../components/LoadingSpinner'

export default function Home() {
  const [restaurants, setRestaurants] = useState([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState(null)
  const [search, setSearch] = useState('')
  const [activeCuisine, setActiveCuisine] = useState('ALL')

  useEffect(() => {
    restaurantApi.getAllRestaurants()
      .then(setRestaurants)
      .catch((err) => setError(getErrorMessage(err)))
      .finally(() => setLoading(false))
  }, [])

  const cuisines = useMemo(() => {
    const set = new Set()
    restaurants.forEach((r) => {
      if (r.cuisine) set.add(r.cuisine.trim())
    })
    return ['ALL', ...Array.from(set).slice(0, 5)]
  }, [restaurants])

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase()
    return restaurants.filter((r) => {
      const matchesCuisine =
        activeCuisine === 'ALL' || r.cuisine?.trim().toLowerCase() === activeCuisine.toLowerCase()
      const matchesQuery =
        !q ||
        r.name?.toLowerCase().includes(q) ||
        r.cuisine?.toLowerCase().includes(q)
      return matchesCuisine && matchesQuery
    })
  }, [restaurants, search, activeCuisine])

  const avgRating = useMemo(() => {
    const rated = restaurants.filter((r) => r.rating != null && r.rating > 0)
    if (rated.length === 0) return '—'
    const avg = rated.reduce((sum, r) => sum + Number(r.rating), 0) / rated.length
    return avg.toFixed(1)
  }, [restaurants])

  if (loading) return <LoadingSpinner label="Loading restaurants" />

  return (
    <div className="space-y-8">
      {/* Editorial 2-column Swiss hero */}
      <section className="border border-ink bg-surface">
        <div className="grid lg:grid-cols-12">
          <div className="flex flex-col justify-between p-6 sm:p-10 lg:col-span-7 lg:border-r lg:border-ink">
            <div>
              <div className="flex items-start gap-3">
                <span className="mt-1 text-2xl leading-none text-ink" aria-hidden="true">✦</span>
                <h1 className="font-display text-4xl font-semibold leading-[1.05] tracking-tight text-ink sm:text-5xl">
                  Fresh local kitchens, built for speed
                </h1>
              </div>
              <p className="mt-5 max-w-md text-sm leading-relaxed text-muted">
                Browse curated neighborhood restaurants, lock live menu inventory in real time, and check out with verified Stripe payments.
              </p>

              {/* Inline rectangular search */}
              <div className="mt-7 flex flex-col gap-0 sm:flex-row">
                <input
                  type="text"
                  placeholder="Search by restaurant name or cuisine…"
                  value={search}
                  onChange={(e) => setSearch(e.target.value)}
                  className="min-h-11 flex-1 rounded-none border border-ink bg-surface px-4 py-2.5 text-sm text-ink placeholder:text-muted/70 focus:border-accent-red focus:outline-none"
                />
                {search && (
                  <button
                    type="button"
                    onClick={() => setSearch('')}
                    className="min-h-11 border border-t-0 border-ink bg-ink px-5 font-mono text-xs uppercase tracking-widest text-white hover:bg-accent-red sm:border-l-0 sm:border-t cursor-pointer"
                  >
                    Clear
                  </button>
                )}
              </div>
            </div>

            <div className="mt-8 flex items-center justify-end gap-2 pt-4 text-xs text-muted">
              <span className="font-bold text-accent-red">*</span>
              <span>Live stock locking &amp; instant Stripe refund support</span>
            </div>
          </div>

          <div className="hidden min-h-72 lg:col-span-5 lg:block">
            <EditorialArt />
          </div>
        </div>

        {/* Bottom 4-column architectural metrics strip */}
        <div className="grid grid-cols-2 divide-y divide-ink border-t border-ink lg:grid-cols-4 lg:divide-x lg:divide-y-0">
          <div className="border-r border-ink px-5 py-4 lg:border-r-0">
            <p className="font-display text-2xl font-bold text-ink">{restaurants.length}</p>
            <p className="font-mono text-[11px] uppercase tracking-wider text-muted">Active kitchens</p>
          </div>
          <div className="px-5 py-4">
            <p className="font-display text-2xl font-bold text-ink">{Math.max(cuisines.length - 1, 0)}</p>
            <p className="font-mono text-[11px] uppercase tracking-wider text-muted">Cuisines listed</p>
          </div>
          <div className="border-r border-ink px-5 py-4 lg:border-r-0">
            <p className="font-display text-2xl font-bold text-ink">{avgRating}</p>
            <p className="font-mono text-[11px] uppercase tracking-wider text-muted">Average rating</p>
          </div>
          <div className="flex flex-wrap items-center gap-1.5 px-5 py-4">
            {cuisines.map((c) => (
              <button
                key={c}
                type="button"
                onClick={() => setActiveCuisine(c)}
                className={`border px-2.5 py-1 font-mono text-[10px] uppercase tracking-wider transition-colors cursor-pointer ${
                  activeCuisine === c
                    ? 'border-ink bg-ink text-white'
                    : 'border-border bg-surface text-ink hover:border-ink'
                }`}
              >
                {c}
              </button>
            ))}
          </div>
        </div>
      </section>

      {error && (
        <div className="border border-accent-red bg-surface px-4 py-3 text-sm text-ink">
          <span className="mr-2 font-mono text-xs font-semibold uppercase text-accent-red">ERR</span>
          Could not load restaurants. Ensure the backend exposes <code className="font-mono">GET /restaurant/all</code>. {error}
        </div>
      )}

      {/* Modular bordered restaurant grid */}
      <section>
        <div className="mb-4 flex items-end justify-between border-b border-ink pb-3">
          <div>
            <p className="font-mono text-[11px] uppercase tracking-widest text-muted">// Directory</p>
            <h2 className="font-display text-2xl font-semibold tracking-tight text-ink">Restaurants</h2>
          </div>
          <p className="font-mono text-xs uppercase tracking-wider text-muted">
            {filtered.length} {filtered.length === 1 ? 'result' : 'results'}
          </p>
        </div>

        {filtered.length === 0 ? (
          <EmptyState
            title="No restaurants found"
            description={search ? 'Try a different search term or cuisine filter.' : 'No restaurants are available yet.'}
          />
        ) : (
          <div className="grid border-l border-t border-ink md:grid-cols-2 xl:grid-cols-3">
            {filtered.map((restaurant, idx) => (
              <Link
                key={restaurant.restaurantId}
                to={`/restaurant/${restaurant.restaurantId}`}
                className="group flex flex-col justify-between border-b border-r border-ink bg-surface p-6 transition-colors hover:bg-surface-raised"
              >
                <div>
                  <div className="mb-5 flex items-center justify-between">
                    <span className="font-mono text-xs font-semibold text-muted">
                      {String(idx + 1).padStart(2, '0')}
                    </span>
                    <span className="border border-ink bg-accent-ice px-2 py-0.5 font-mono text-[10px] font-semibold uppercase tracking-wider text-ink">
                      {restaurant.cuisine || 'Kitchen'}
                    </span>
                  </div>

                  <div className="mb-4 flex h-12 w-12 items-center justify-center border border-ink bg-ink font-display text-lg font-bold text-white transition-colors group-hover:border-accent-red group-hover:bg-accent-red">
                    {restaurant.name?.charAt(0)?.toUpperCase() || 'F'}
                  </div>

                  <h3 className="font-display text-xl font-semibold tracking-tight text-ink">
                    {restaurant.name}
                  </h3>
                  {restaurant.description && (
                    <p className="mt-2 line-clamp-2 text-sm text-muted">{restaurant.description}</p>
                  )}
                </div>

                <div className="mt-6 flex items-center justify-between border-t border-border pt-4">
                  {restaurant.rating != null && restaurant.rating > 0 ? (
                    <p className="font-mono text-xs font-semibold text-ink">
                      ★ {Number(restaurant.rating).toFixed(1)}
                    </p>
                  ) : (
                    <span className="font-mono text-xs text-muted">NEW</span>
                  )}
                  <span className="font-mono text-xs font-semibold uppercase tracking-wider text-ink group-hover:text-accent-red">
                    View menu ↗
                  </span>
                </div>
              </Link>
            ))}
          </div>
        )}
      </section>
    </div>
  )
}
