import { useEffect, useState } from 'react'
import * as adminApi from '../api/admin'
import { useToast } from '../context/ToastContext'
import { formatCurrency, formatDate, getErrorMessage } from '../utils/constants'
import Button from '../components/Button'
import LoadingSpinner from '../components/LoadingSpinner'
import EmptyState from '../components/EmptyState'
import Badge from '../components/Badge'
import RestaurantsTab from './RestaurantsTab'

const ALL_ROLES = ['CUSTOMER', 'RESTAURANT_OWNER', 'ADMIN', 'DELIVERY_GUY']

const TABS = [
  { key: 'users', label: 'Users' },
  { key: 'restaurants', label: 'Restaurants' },
]

export default function AdminDashboard() {
  const [tab, setTab] = useState('users')

  return (
    <div className="space-y-6">
      <div className="border-b border-ink pb-4">
        <p className="font-mono text-[11px] uppercase tracking-widest text-muted">// Operations</p>
        <h1 className="font-display text-3xl font-semibold tracking-tight text-ink">Admin dashboard</h1>
      </div>

      <div className="flex border-b border-ink">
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

      {tab === 'users' && <UsersTab />}
      {tab === 'restaurants' && <RestaurantsTab />}
    </div>
  )
}

function UsersTab() {
  const toast = useToast()
  const [users, setUsers] = useState([])
  const [loading, setLoading] = useState(true)
  const [page, setPage] = useState(0)
  const [roleFilter, setRoleFilter] = useState('')
  const [expandedId, setExpandedId] = useState(null)
  const size = 10

  const load = async () => {
    setLoading(true)
    try {
      const data = await adminApi.getAllUsers({
        page,
        size,
        dir: 'asc',
        sort: 'userId',
        ...(roleFilter ? { role: roleFilter } : {}),
      })
      setUsers(data)
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    load()
  }, [page, roleFilter])

  const toggleExpand = (userId) => {
    setExpandedId((prev) => (prev === userId ? null : userId))
  }

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <h2 className="font-display text-lg font-semibold text-ink">All users</h2>
        <select
          value={roleFilter}
          onChange={(e) => { setRoleFilter(e.target.value); setPage(0); setExpandedId(null) }}
        >
          <option value="">All roles</option>
          {ALL_ROLES.map((r) => (
            <option key={r} value={r}>{r.replace('_', ' ')}</option>
          ))}
        </select>
      </div>

      {loading ? (
        <LoadingSpinner label="Loading users" />
      ) : users.length === 0 ? (
        <EmptyState title="No users found" description="Try a different role filter." />
      ) : (
        <div className="divide-y divide-ink border border-ink bg-surface">
          {users.map((user) => (
            <div key={user.userId}>
              <button
                onClick={() => toggleExpand(user.userId)}
                className="flex w-full items-center justify-between px-4 py-3.5 text-left transition-colors hover:bg-surface-raised cursor-pointer"
              >
                <div>
                  <p className="font-medium text-ink">{user.userName}</p>
                  <p className="font-mono text-xs text-muted">{user.userEmail}</p>
                </div>
                <div className="flex items-center gap-3">
                  <Badge status={user.userRole} />
                  <span className="font-mono text-xs text-muted">{expandedId === user.userId ? '[-]' : '[+]'}</span>
                </div>
              </button>

              {expandedId === user.userId && (
                <UserDetailPanel user={user} onUpdated={load} toast={toast} />
              )}
            </div>
          ))}
        </div>
      )}

      <div className="flex justify-center gap-3 pt-2">
        <Button
          variant="secondary"
          size="sm"
          disabled={page === 0}
          onClick={() => { setPage((p) => p - 1); setExpandedId(null) }}
        >
          ← Previous
        </Button>
        <Button
          variant="secondary"
          size="sm"
          disabled={users.length < size}
          onClick={() => { setPage((p) => p + 1); setExpandedId(null) }}
        >
          Next →
        </Button>
      </div>
    </div>
  )
}

function UserDetailPanel({ user, onUpdated, toast }) {
  const [form, setForm] = useState({
    userEmail: user.userEmail || '',
    userName: user.userName || '',
    phoneNumber: user.phoneNumber || '',
    userRole: user.userRole,
  })
  const [saving, setSaving] = useState(false)

  const [orders, setOrders] = useState([])
  const [ordersLoading, setOrdersLoading] = useState(true)

  useEffect(() => {
    setOrdersLoading(true)
    adminApi.getUserOrderHistory(user.userId, { page: 0, size: 5, sortBy: 'createdAt', direction: 'descending' })
      .then(setOrders)
      .catch((err) => toast.error(getErrorMessage(err)))
      .finally(() => setOrdersLoading(false))
  }, [user.userId])

  const handleSave = async (e) => {
    e.preventDefault()
    setSaving(true)
    try {
      await adminApi.updateUserById(user.userId, form)
      toast.success('User updated')
      onUpdated()
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="border-t border-ink bg-surface-raised px-5 py-5">
      <div className="grid gap-6 sm:grid-cols-2">
        <div>
          <h3 className="mb-3 font-mono text-xs font-semibold uppercase tracking-widest text-ink">// Edit user</h3>
          <form onSubmit={handleSave} className="space-y-3">
            <div>
              <label className="block font-mono text-[11px] uppercase tracking-wider text-ink">Name</label>
              <input
                value={form.userName}
                onChange={(e) => setForm({ ...form, userName: e.target.value })}
                className="mt-1 w-full rounded-none border border-ink bg-surface px-3 py-2 text-sm text-ink"
                required
              />
            </div>
            <div>
              <label className="block font-mono text-[11px] uppercase tracking-wider text-ink">Email</label>
              <input
                type="email"
                value={form.userEmail}
                onChange={(e) => setForm({ ...form, userEmail: e.target.value })}
                className="mt-1 w-full rounded-none border border-ink bg-surface px-3 py-2 text-sm text-ink"
                required
              />
            </div>
            <div>
              <label className="block font-mono text-[11px] uppercase tracking-wider text-ink">Phone</label>
              <input
                value={form.phoneNumber}
                onChange={(e) => setForm({ ...form, phoneNumber: e.target.value })}
                className="mt-1 w-full rounded-none border border-ink bg-surface px-3 py-2 text-sm text-ink"
              />
            </div>
            <div>
              <label className="block font-mono text-[11px] uppercase tracking-wider text-ink">Role</label>
              <select
                value={form.userRole}
                onChange={(e) => setForm({ ...form, userRole: e.target.value })}
                className="mt-1 w-full"
              >
                {ALL_ROLES.map((r) => (
                  <option key={r} value={r}>{r.replace('_', ' ')}</option>
                ))}
              </select>
            </div>
            <Button type="submit" size="sm" disabled={saving}>
              {saving ? 'Saving…' : 'Save changes'}
            </Button>
          </form>
        </div>

        <div>
          <h3 className="mb-3 font-mono text-xs font-semibold uppercase tracking-widest text-ink">// Recent orders</h3>
          {ordersLoading ? (
            <p className="text-sm text-muted">Loading…</p>
          ) : orders.length === 0 ? (
            <p className="text-sm text-muted">No orders yet.</p>
          ) : (
            <div className="divide-y divide-border border border-ink bg-surface">
              {orders.map((order) => (
                <div key={order.orderId} className="px-3.5 py-2.5">
                  <div className="flex items-center justify-between">
                    <p className="font-mono text-xs font-semibold text-ink">ORDER #{order.orderId}</p>
                    <Badge status={order.status} />
                  </div>
                  <div className="mt-1 flex items-center justify-between text-xs text-muted">
                    <span>{order.restaurantName}</span>
                    <span className="font-mono">{formatDate(order.createdTime)}</span>
                  </div>
                  <p className="mt-1 font-mono text-xs font-bold text-ink">{formatCurrency(order.totalAmt)}</p>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  )
}
