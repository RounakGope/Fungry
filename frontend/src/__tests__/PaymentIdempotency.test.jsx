import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, fireEvent, waitFor, cleanup } from '@testing-library/react'
import StripePayment from '../components/StripePayment'
import PaymentForm from '../components/StripePayment/PaymentForm'
import * as paymentApi from '../api/payment'

const mockConfirmPayment = vi.fn()

vi.mock('@stripe/react-stripe-js', () => ({
  Elements: ({ children }) => <div data-testid="stripe-elements">{children}</div>,
  PaymentElement: () => <div data-testid="payment-element" />,
  useStripe: () => ({ confirmPayment: mockConfirmPayment }),
  useElements: () => ({}),
}))

vi.mock('../lib/stripe', () => ({
  stripePromise: Promise.resolve({}),
}))

vi.mock('../api/payment', () => ({
  createPaymentIntent: vi.fn(),
}))

vi.mock('../hooks/useOrderStatusPoll', () => ({
  useOrderStatusPoll: () => 'CREATED',
}))

describe('Frontend Double-Pay & Idempotency Protection', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  afterEach(() => {
    cleanup()
  })

  it('IDEM-FE-01: StripePayment sends deterministic Idempotency-Key header for the order', async () => {
    paymentApi.createPaymentIntent.mockResolvedValueOnce({
      clientSecret: 'pi_test_secret_42',
      idempotencyKey: 'order-42-intent',
    })

    render(<StripePayment orderId={42} onConfirmed={vi.fn()} />)

    await waitFor(() => {
      expect(screen.getByTestId('stripe-elements')).toBeTruthy()
    })

    expect(paymentApi.createPaymentIntent).toHaveBeenCalledTimes(1)
    expect(paymentApi.createPaymentIntent).toHaveBeenCalledWith(42, 'order-42-intent')
  })

  it('IDEM-FE-02: Rapid double-click on Pay now submits stripe.confirmPayment only ONCE', async () => {
    let resolveConfirm
    mockConfirmPayment.mockImplementation(
      () => new Promise((resolve) => { resolveConfirm = resolve })
    )

    render(<PaymentForm orderId={42} onConfirmed={vi.fn()} />)

    const form = screen.getByRole('button', { name: /pay now/i }).closest('form')

    // Fire two synchronous submits in the same tick (before React re-renders disabled state)
    fireEvent.submit(form)
    fireEvent.submit(form)

    expect(mockConfirmPayment).toHaveBeenCalledTimes(1)

    resolveConfirm({ paymentIntent: { status: 'succeeded' } })
    expect(await screen.findByText(/confirming your order/i)).toBeTruthy()
  })
})
