// src/components/StripePayment/PaymentForm.jsx
import { useEffect, useRef, useState } from 'react'
import { PaymentElement, useElements, useStripe } from '@stripe/react-stripe-js'
import Button from '../Button'
import { useOrderStatusPoll } from '../../hooks/useOrderStatusPoll'

export default function PaymentForm({ orderId, onConfirmed }) {
  const stripe = useStripe()
  const elements = useElements()
  const [submitting, setSubmitting] = useState(false)
  const [errorMsg, setErrorMsg] = useState(null)
  const [waitingOnWebhook, setWaitingOnWebhook] = useState(false)

  const pollStatus = useOrderStatusPoll(orderId, waitingOnWebhook)
  const confirmedRef = useRef(false)
  const submittingRef = useRef(false)

  useEffect(() => {
    if (pollStatus === 'CONFIRMED' && !confirmedRef.current) {
      confirmedRef.current = true
      onConfirmed()
    }
  }, [pollStatus, onConfirmed])

  const handleSubmit = async (e) => {
    e.preventDefault()
    if (!stripe || !elements || submittingRef.current) return

    submittingRef.current = true
    setSubmitting(true)
    setErrorMsg(null)

    try {
      const { error, paymentIntent } = await stripe.confirmPayment({
        elements,
        redirect: 'if_required',
      })

      if (error) {
        setErrorMsg(error.message)
        return
      }

      if (paymentIntent?.status === 'succeeded' || paymentIntent?.status === 'processing') {
        setWaitingOnWebhook(true)
      }
    } finally {
      submittingRef.current = false
      setSubmitting(false)
    }
  }

  if (waitingOnWebhook) {
    if (pollStatus === 'timeout') {
      return (
        <p className="text-sm text-ink">
          Payment received — confirming your order is taking longer than usual.
          We'll update your order status shortly.
        </p>
      )
    }
    return <p className="font-mono text-xs uppercase tracking-wider text-ink">Payment received, confirming your order…</p>
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-4">
      <PaymentElement />
      {errorMsg && <p className="text-sm text-accent-red">{errorMsg}</p>}
      <Button type="submit" className="w-full" disabled={!stripe || submitting}>
        {submitting ? 'Processing…' : 'Pay now'}
      </Button>
    </form>
  )
}
