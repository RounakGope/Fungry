import { useState, useEffect } from 'react'
import { useNavigate } from 'react-router-dom'
import * as addressApi from '../api/address'
import * as orderApi from '../api/order'
import { useCart } from '../context/CartContext'
import { useToast } from '../context/ToastContext'
import { formatCurrency, getErrorMessage } from '../utils/constants'
import Button from '../components/Button'
import Card from '../components/Card'
import Input from '../components/Input'
import LoadingSpinner from '../components/LoadingSpinner'
import EmptyState from '../components/EmptyState'
import StripePayment from '../components/StripePayment'

const emptyAddressForm = { houseNumber: '', address: '', landMark: '', state: '', country: '', zipCode: '' }

export default function Checkout() {
  const { total, fetchCart } = useCart()
  const toast = useToast()
  const navigate = useNavigate()

  const [addresses, setAddresses] = useState([])
  const [selectedAddressId, setSelectedAddressId] = useState(null)
  const [loading, setLoading] = useState(true)

  const [step, setStep] = useState('address') // 'address' | 'payment-method' | 'cod' | 'online'
  const [orderId, setOrderId] = useState(null)
  const [orderTotal, setOrderTotal] = useState(0)
  const [submitting, setSubmitting] = useState(false)

  const [showAddForm, setShowAddForm] = useState(false)
  const [addressForm, setAddressForm] = useState(emptyAddressForm)
  const [savingAddress, setSavingAddress] = useState(false)

  const loadAddresses = async () => {
    const data = await addressApi.getUserAddresses()
    setAddresses(data)
    return data
  }

  useEffect(() => {
    let cancelled = false

    const init = async () => {
      try {
        const data = await loadAddresses()
        if (cancelled) return
        if (data.length > 0) {
          setSelectedAddressId(data[0].addressId)
        } else {
          setShowAddForm(true)
        }
      } catch (err) {
        if (!cancelled) toast.error(getErrorMessage(err))
      } finally {
        if (!cancelled) setLoading(false)
      }
    }

    init()
    return () => {
      cancelled = true
    }
  }, [])

  const handleAddAddress = async (e) => {
    e.preventDefault()
    setSavingAddress(true)
    try {
      const payload = {
        houseNumber: Number(addressForm.houseNumber),
        address: addressForm.address,
        landMark: addressForm.landMark,
        state: addressForm.state,
        country: addressForm.country,
        zipCode: Number(addressForm.zipCode),
      }
      const created = await addressApi.createAddress(payload)
      toast.success('Address added')
      setAddressForm(emptyAddressForm)
      setShowAddForm(false)
      const data = await loadAddresses()
      const newId = created?.addressId ?? data[data.length - 1]?.addressId
      if (newId) setSelectedAddressId(newId)
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setSavingAddress(false)
    }
  }

  const handleContinueToPayment = async () => {
    if (!selectedAddressId) {
      toast.error('Select a delivery address')
      return
    }
    setSubmitting(true)
    try {
      const order = await orderApi.createOrder()
      await orderApi.setOrderAddress(order.orderId, selectedAddressId)
      setOrderTotal(total)
      await fetchCart()
      setOrderId(order.orderId)
      setStep('payment-method')
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setSubmitting(false)
    }
  }

  const handleConfirmCod = async () => {
    setSubmitting(true)
    try {
      await orderApi.confirmCodOrder(orderId)
      toast.success('Order confirmed')
      navigate(`/orders/${orderId}`)
    } catch (err) {
      toast.error(getErrorMessage(err))
    } finally {
      setSubmitting(false)
    }
  }

  if (loading) return <LoadingSpinner />

  const stepIndex = step === 'address' ? 1 : step === 'payment-method' ? 2 : 3

  const StepHeader = ({ title }) => (
    <div className="mb-6 border-b border-ink pb-4">
      <div className="mb-2 flex items-center gap-4 font-mono text-[11px] uppercase tracking-widest">
        <span className={stepIndex === 1 ? 'font-semibold text-accent-red' : 'text-muted'}>01 Address</span>
        <span className="text-border">/</span>
        <span className={stepIndex === 2 ? 'font-semibold text-accent-red' : 'text-muted'}>02 Method</span>
        <span className="text-border">/</span>
        <span className={stepIndex === 3 ? 'font-semibold text-accent-red' : 'text-muted'}>03 Confirm</span>
      </div>
      <h1 className="font-display text-3xl font-semibold tracking-tight text-ink">{title}</h1>
    </div>
  )

  if (step === 'address') {
    return (
      <div className="max-w-2xl">
        <StepHeader title="Select delivery address" />

        {addresses.length === 0 && !showAddForm ? (
          <EmptyState
            title="No saved addresses"
            description="Add a delivery address to continue."
            action={<Button onClick={() => setShowAddForm(true)}>Add address</Button>}
          />
        ) : (
          <div className="mb-4 divide-y divide-ink border border-ink bg-surface">
            {addresses.map((addr) => {
              const selected = selectedAddressId === addr.addressId
              return (
                <div
                  key={addr.addressId}
                  onClick={() => setSelectedAddressId(addr.addressId)}
                  className={`cursor-pointer p-4 transition-colors ${
                    selected ? 'bg-accent-ice/60 border-l-4 border-l-ink' : 'hover:bg-surface-raised'
                  }`}
                >
                  <div className="flex items-center justify-between">
                    <p className="font-medium text-ink">
                      {addr.houseNumber}, {addr.address}
                    </p>
                    {selected && (
                      <span className="font-mono text-[10px] font-semibold uppercase tracking-widest text-ink">
                        [Selected]
                      </span>
                    )}
                  </div>
                  {addr.landMark && (
                    <p className="mt-0.5 text-sm text-muted">Landmark: {addr.landMark}</p>
                  )}
                  <p className="mt-0.5 font-mono text-xs text-muted">{addr.state} — {addr.zipCode}</p>
                </div>
              )
            })}
          </div>
        )}

        {addresses.length > 0 && !showAddForm && (
          <Button variant="secondary" size="sm" className="mb-5" onClick={() => setShowAddForm(true)}>
            + Add new address
          </Button>
        )}

        {showAddForm && (
          <Card className="mb-5 bg-surface-raised">
            <h3 className="mb-4 font-mono text-xs font-semibold uppercase tracking-widest text-ink">
              // New address
            </h3>
            <form onSubmit={handleAddAddress} className="space-y-3">
              <div className="grid gap-3 sm:grid-cols-2">
                <Input
                  label="House / flat no."
                  type="number"
                  value={addressForm.houseNumber}
                  onChange={(e) => setAddressForm({ ...addressForm, houseNumber: e.target.value })}
                  required
                />
                <Input
                  label="ZIP code"
                  type="number"
                  value={addressForm.zipCode}
                  onChange={(e) => setAddressForm({ ...addressForm, zipCode: e.target.value })}
                  required
                />
              </div>
              <Input
                label="Address"
                value={addressForm.address}
                onChange={(e) => setAddressForm({ ...addressForm, address: e.target.value })}
                required
              />
              <Input
                label="Landmark (optional)"
                value={addressForm.landMark}
                onChange={(e) => setAddressForm({ ...addressForm, landMark: e.target.value })}
              />
              <div className="grid gap-3 sm:grid-cols-2">
                <Input
                  label="State"
                  value={addressForm.state}
                  onChange={(e) => setAddressForm({ ...addressForm, state: e.target.value })}
                  required
                />
                <Input
                  label="Country"
                  value={addressForm.country}
                  onChange={(e) => setAddressForm({ ...addressForm, country: e.target.value })}
                  required
                />
              </div>
              <div className="flex gap-2 pt-2">
                <Button type="submit" size="sm" disabled={savingAddress}>
                  {savingAddress ? 'Saving…' : 'Save address'}
                </Button>
                {addresses.length > 0 && (
                  <Button
                    type="button"
                    size="sm"
                    variant="secondary"
                    onClick={() => { setShowAddForm(false); setAddressForm(emptyAddressForm) }}
                  >
                    Cancel
                  </Button>
                )}
              </div>
            </form>
          </Card>
        )}

        <Card className="bg-surface-raised">
          <div className="flex items-center justify-between">
            <span className="font-mono text-xs uppercase tracking-widest text-muted">Order total</span>
            <span className="font-mono text-xl font-bold text-ink">{formatCurrency(total)}</span>
          </div>
          <Button
            className="mt-4 w-full"
            disabled={submitting || !selectedAddressId}
            onClick={handleContinueToPayment}
          >
            {submitting ? 'Creating order…' : 'Continue to payment ↗'}
          </Button>
        </Card>
      </div>
    )
  }

  if (step === 'payment-method') {
    return (
      <div className="max-w-2xl">
        <StepHeader title="Choose payment method" />
        <div className="grid border-l border-t border-ink sm:grid-cols-2">
          <button
            type="button"
            onClick={() => setStep('cod')}
            className="border-b border-r border-ink bg-surface p-6 text-left transition-colors hover:bg-surface-raised cursor-pointer"
          >
            <span className="font-mono text-xs text-muted">01</span>
            <p className="mt-2 font-display text-lg font-semibold text-ink">Cash on delivery</p>
            <p className="mt-1 text-sm text-muted">Pay when your order arrives.</p>
          </button>
          <button
            type="button"
            onClick={() => setStep('online')}
            className="border-b border-r border-ink bg-surface p-6 text-left transition-colors hover:bg-accent-ice/40 cursor-pointer"
          >
            <span className="font-mono text-xs text-accent-red">02 // STRIPE</span>
            <p className="mt-2 font-display text-lg font-semibold text-ink">Pay online</p>
            <p className="mt-1 text-sm text-muted">Card, UPI, or other verified methods.</p>
          </button>
        </div>
      </div>
    )
  }

  if (step === 'cod') {
    return (
      <div className="max-w-md">
        <StepHeader title="Confirm COD" />
        <Card>
          <p className="mb-5 text-sm text-ink">
            Confirm cash on delivery for <span className="font-mono font-bold">{formatCurrency(orderTotal)}</span>?
          </p>
          <Button className="w-full" disabled={submitting} onClick={handleConfirmCod}>
            {submitting ? 'Confirming…' : 'Confirm order ↗'}
          </Button>
        </Card>
      </div>
    )
  }

  if (step === 'online') {
    return (
      <div className="max-w-md">
        <StepHeader title={`Pay ${formatCurrency(orderTotal)}`} />
        <Card>
          <StripePayment
            orderId={orderId}
            onConfirmed={() => navigate(`/orders/${orderId}`)}
          />
        </Card>
      </div>
    )
  }
}
