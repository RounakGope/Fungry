import { useEffect, useState } from 'react'
import * as addressApi from '../api/address'
import * as usersApi from '../api/users'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../context/ToastContext'
import { getErrorMessage } from '../utils/constants'
import Button from '../components/Button'
import Card from '../components/Card'
import Input from '../components/Input'
import Modal from '../components/Modal'
import LoadingSpinner from '../components/LoadingSpinner'

const emptyAddress = { street: '', city: '', state: '', zipCode: '', country: '', isDefault: false }

export default function Profile() {
  const { user, refreshMe } = useAuth()
  const toast = useToast()
  const [phone, setPhone] = useState(user?.phone || '')
  const [passwords, setPasswords] = useState({ currentPassword: '', newPassword: '', confirm: '' })
  const [addresses, setAddresses] = useState([])
  const [loading, setLoading] = useState(true)
  const [addressForm, setAddressForm] = useState(emptyAddress)
  const [editingId, setEditingId] = useState(null)
  const [deleteId, setDeleteId] = useState(null)
  const [saving, setSaving] = useState(false)

  const loadAddresses = () => addressApi.getUserAddresses().then(setAddresses)

  useEffect(() => {
    loadAddresses()
      .catch((err) => toast.error(getErrorMessage(err)))
      .finally(() => setLoading(false))
  }, [])

  const handlePhoneUpdate = async (e) => {
    e.preventDefault()
    setSaving(true)
    try {
      await usersApi.updatePhone({ number: phone })
      await refreshMe()
      toast.success('Phone updated')
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setSaving(false)
    }
  }

  const handlePasswordUpdate = async (e) => {
    e.preventDefault()
    if (passwords.newPassword !== passwords.confirm) {
      toast.error('New passwords do not match')
      return
    }
    setSaving(true)
    try {
      await usersApi.updatePassword({
        oldPassword: passwords.currentPassword,
        newPassword: passwords.newPassword,
      })
      setPasswords({ currentPassword: '', newPassword: '', confirm: '' })
      toast.success('Password updated')
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setSaving(false)
    }
  }

  const handleSaveAddress = async (e) => {
    e.preventDefault()
    setSaving(true)
    try {
      const payload = {
        ...addressForm,
        zipCode: addressForm.zipCode,
      }
      if (editingId) {
        await addressApi.updateAddress(editingId, payload)
        toast.success('Address updated')
      } else {
        await addressApi.createAddress(payload)
        toast.success('Address added')
      }
      setAddressForm(emptyAddress)
      setEditingId(null)
      await loadAddresses()
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setSaving(false)
    }
  }

  const handleDeleteAddress = async () => {
    setSaving(true)
    try {
      await addressApi.deleteAddress(deleteId)
      toast.success('Address deleted')
      setDeleteId(null)
      await loadAddresses()
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setSaving(false)
    }
  }

  const startEdit = (addr) => {
    setEditingId(addr.id ?? addr.addressId)
    setAddressForm({
      street: addr.street ?? addr.address ?? '',
      city: addr.city ?? '',
      state: addr.state ?? '',
      zipCode: addr.zipCode ?? '',
      country: addr.country ?? '',
      isDefault: addr.isDefault ?? false,
    })
  }

  if (loading) return <LoadingSpinner />

  return (
    <div className="max-w-2xl space-y-8">
      <div className="border-b border-ink pb-4">
        <p className="font-mono text-[11px] uppercase tracking-widest text-muted">// Settings</p>
        <h1 className="font-display text-3xl font-semibold tracking-tight text-ink">Profile</h1>
      </div>

      <Card>
        <h2 className="font-mono text-xs font-semibold uppercase tracking-widest text-muted">// Account</h2>
        <dl className="mt-4 divide-y divide-border text-sm">
          <div className="flex justify-between py-2.5">
            <dt className="font-mono text-xs uppercase text-muted">Username</dt>
            <dd className="font-medium text-ink">{user.username}</dd>
          </div>
          <div className="flex justify-between py-2.5">
            <dt className="font-mono text-xs uppercase text-muted">Email</dt>
            <dd className="font-mono text-xs text-ink">{user.email}</dd>
          </div>
        </dl>
      </Card>

      <Card>
        <h2 className="mb-4 font-mono text-xs font-semibold uppercase tracking-widest text-muted">// Update phone</h2>
        <form onSubmit={handlePhoneUpdate} className="flex gap-3">
          <div className="flex-1">
            <Input value={phone} onChange={(e) => setPhone(e.target.value)} placeholder="Phone number" />
          </div>
          <Button type="submit" size="sm" disabled={saving}>Save</Button>
        </form>
      </Card>

      <Card>
        <h2 className="mb-4 font-mono text-xs font-semibold uppercase tracking-widest text-muted">// Change password</h2>
        <form onSubmit={handlePasswordUpdate} className="space-y-3">
          <Input type="password" label="Current password" value={passwords.currentPassword} onChange={(e) => setPasswords({ ...passwords, currentPassword: e.target.value })} required />
          <Input type="password" label="New password" value={passwords.newPassword} onChange={(e) => setPasswords({ ...passwords, newPassword: e.target.value })} required />
          <Input type="password" label="Confirm new password" value={passwords.confirm} onChange={(e) => setPasswords({ ...passwords, confirm: e.target.value })} required />
          <Button type="submit" size="sm" disabled={saving}>Update password</Button>
        </form>
      </Card>

      <section className="space-y-4">
        <div className="border-b border-ink pb-2">
          <h2 className="font-display text-xl font-semibold text-ink">Addresses</h2>
        </div>

        <Card className="bg-surface-raised">
          <h3 className="mb-4 font-mono text-xs font-semibold uppercase tracking-widest text-ink">
            {editingId ? '// Edit address' : '// Add address'}
          </h3>
          <form onSubmit={handleSaveAddress} className="space-y-3">
            <Input label="Street" value={addressForm.street} onChange={(e) => setAddressForm({ ...addressForm, street: e.target.value })} required />
            <Input label="City" value={addressForm.city} onChange={(e) => setAddressForm({ ...addressForm, city: e.target.value })} required />
            <div className="grid gap-3 sm:grid-cols-2">
              <Input label="State" value={addressForm.state} onChange={(e) => setAddressForm({ ...addressForm, state: e.target.value })} required />
              <Input label="ZIP code" value={addressForm.zipCode} onChange={(e) => setAddressForm({ ...addressForm, zipCode: e.target.value })} required />
            </div>
            <Input label="Country" value={addressForm.country} onChange={(e) => setAddressForm({ ...addressForm, country: e.target.value })} required />
            <label className="flex items-center gap-2 text-sm text-ink">
              <input
                type="checkbox"
                checked={addressForm.isDefault}
                onChange={(e) => setAddressForm({ ...addressForm, isDefault: e.target.checked })}
              />
              Set as default address
            </label>
            <div className="flex gap-2 pt-2">
              <Button type="submit" size="sm" disabled={saving}>{editingId ? 'Update' : 'Add'}</Button>
              {editingId && (
                <Button type="button" size="sm" variant="secondary" onClick={() => { setEditingId(null); setAddressForm(emptyAddress) }}>Cancel</Button>
              )}
            </div>
          </form>
        </Card>

        {addresses.length > 0 && (
          <div className="divide-y divide-ink border border-ink bg-surface">
            {addresses.map((addr) => {
              const id = addr.id ?? addr.addressId
              return (
                <div key={id} className="flex items-start justify-between p-4">
                  <div className="text-sm">
                    <p className="font-medium text-ink">
                      {addr.street || addr.address}{addr.city ? `, ${addr.city}` : ''}
                    </p>
                    <p className="font-mono text-xs text-muted">
                      {addr.state} {addr.zipCode}{addr.isDefault ? ' · DEFAULT' : ''}
                    </p>
                  </div>
                  <div className="flex gap-2">
                    <Button size="sm" variant="secondary" onClick={() => startEdit(addr)}>Edit</Button>
                    <Button size="sm" variant="danger" onClick={() => setDeleteId(id)}>Delete</Button>
                  </div>
                </div>
              )
            })}
          </div>
        )}
      </section>

      <Modal
        open={!!deleteId}
        onClose={() => setDeleteId(null)}
        title="Delete address?"
        confirmLabel="Delete"
        variant="danger"
        loading={saving}
        onConfirm={handleDeleteAddress}
      >
        This address will be permanently removed.
      </Modal>
    </div>
  )
}
