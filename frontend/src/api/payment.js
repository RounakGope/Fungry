import api from './client'

/** Create a Stripe PaymentIntent for an order with an Idempotency-Key header. Returns { clientSecret, idempotencyKey }. */
export const createPaymentIntent = (orderId, idempotencyKey) =>
  api.post(
    `/payment/create-intent/${orderId}`,
    null,
    idempotencyKey ? { headers: { 'Idempotency-Key': idempotencyKey } } : undefined
  ).then((r) => r.data)