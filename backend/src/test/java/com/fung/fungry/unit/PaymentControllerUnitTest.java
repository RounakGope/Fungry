package com.fung.fungry.unit;

import com.fung.fungry.Configuration.UserPrincipal;
import com.fung.fungry.Controller.PaymentController;
import com.fung.fungry.Enums.OrderStatus;
import com.fung.fungry.Enums.PaymentMode;
import com.fung.fungry.Enums.PaymentStatus;
import com.fung.fungry.Enums.UserRole;
import com.fung.fungry.Exception.OrderOperationException;
import com.fung.fungry.Exception.ResourceNotFoundException;
import com.fung.fungry.Model.Address;
import com.fung.fungry.Model.Order;
import com.fung.fungry.Model.User;
import com.fung.fungry.Repository.OrderRepository;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.Event;
import com.stripe.model.EventDataObjectDeserializer;
import com.stripe.model.PaymentIntent;
import com.stripe.net.RequestOptions;
import com.stripe.net.Webhook;
import com.stripe.param.PaymentIntentCreateParams;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Pure Mockito unit tests for Stripe payment intent creation and webhook handling
 * in PaymentController (mocks Stripe SDK static methods; zero live Stripe API calls).
 */
@ExtendWith(MockitoExtension.class)
class PaymentControllerUnitTest {

    private static final String TEST_WEBHOOK_SECRET = "whsec_unit_test_secret";

    @Mock
    private OrderRepository orderRepository;

    @InjectMocks
    private PaymentController paymentController;

    @BeforeEach
    void injectWebhookSecret() {
        ReflectionTestUtils.setField(paymentController, "webhookSecret", TEST_WEBHOOK_SECRET);
    }

    @Test
    @DisplayName("STRIPE-01: createIntent rejects missing order, wrong user (IDOR), non-CREATED status, and missing address")
    void stripe01_createIntentPreconditionGuards() {
        User owner = buildUser(1L);
        User otherUser = buildUser(2L);
        UserPrincipal ownerPrincipal = new UserPrincipal(owner);
        UserPrincipal otherPrincipal = new UserPrincipal(otherUser);

        // Missing order
        when(orderRepository.findByIdForUpdate(404L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> paymentController.createIntent(404L, null, ownerPrincipal))
                .isInstanceOf(ResourceNotFoundException.class);

        // Wrong user
        Order order = buildPayableOrder(10L, owner, 500L);
        when(orderRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(order));
        assertThatThrownBy(() -> paymentController.createIntent(10L, null, otherPrincipal))
                .isInstanceOf(OrderOperationException.class)
                .hasMessageContaining("mismatch");

        // Wrong status (already confirmed)
        order.setStatus(OrderStatus.CONFIRMED);
        assertThatThrownBy(() -> paymentController.createIntent(10L, null, ownerPrincipal))
                .isInstanceOf(OrderOperationException.class)
                .hasMessageContaining("not awaiting payment");

        // Missing address
        order.setStatus(OrderStatus.CREATED);
        order.setAddress(null);
        assertThatThrownBy(() -> paymentController.createIntent(10L, null, ownerPrincipal))
                .isInstanceOf(OrderOperationException.class)
                .hasMessageContaining("delivery address");
    }

    @Test
    @DisplayName("STRIPE-02: createIntent converts INR to paise (*100), forwards Idempotency-Key in Stripe RequestOptions, and persists intent ID")
    void stripe02_createIntentCreatesNewPaymentIntentWithIdempotencyKey() throws Exception {
        User owner = buildUser(1L);
        Order order = buildPayableOrder(10L, owner, 450L);
        when(orderRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(order));

        PaymentIntent mockIntent = mock(PaymentIntent.class);
        when(mockIntent.getId()).thenReturn("pi_new_123");
        when(mockIntent.getClientSecret()).thenReturn("pi_new_123_secret_abc");

        try (MockedStatic<PaymentIntent> intentStatic = mockStatic(PaymentIntent.class)) {
            ArgumentCaptor<PaymentIntentCreateParams> paramsCaptor =
                    ArgumentCaptor.forClass(PaymentIntentCreateParams.class);
            ArgumentCaptor<RequestOptions> optionsCaptor =
                    ArgumentCaptor.forClass(RequestOptions.class);
            intentStatic.when(() -> PaymentIntent.create(paramsCaptor.capture(), optionsCaptor.capture()))
                    .thenReturn(mockIntent);

            ResponseEntity<Map<String, String>> response =
                    paymentController.createIntent(10L, "client-idem-key-10", new UserPrincipal(owner));

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody())
                    .containsEntry("clientSecret", "pi_new_123_secret_abc")
                    .containsEntry("idempotencyKey", "client-idem-key-10");

            PaymentIntentCreateParams sent = paramsCaptor.getValue();
            assertThat(sent.getAmount()).isEqualTo(45000L); // 450 INR -> 45000 paise
            assertThat(sent.getCurrency()).isEqualTo("inr");
            assertThat(sent.getMetadata()).containsEntry("orderId", "10");
            assertThat(optionsCaptor.getValue().getIdempotencyKey()).isEqualTo("client-idem-key-10");

            assertThat(order.getStripePaymentIntentId()).isEqualTo("pi_new_123");
            assertThat(order.getPaymentIdempotencyKey()).isEqualTo("client-idem-key-10");
            assertThat(order.getPaymentMode()).isEqualTo(PaymentMode.ONLINE);
            verify(orderRepository).save(order);
        }
    }

    @Test
    @DisplayName("STRIPE-03: createIntent reuses existing non-canceled PaymentIntent without creating a duplicate")
    void stripe03_createIntentReusesPendingIntentIdempotently() throws Exception {
        User owner = buildUser(1L);
        Order order = buildPayableOrder(10L, owner, 450L);
        order.setStripePaymentIntentId("pi_existing_999");
        order.setPaymentIdempotencyKey("order-10-attempt-0");
        when(orderRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(order));

        PaymentIntent existingIntent = mock(PaymentIntent.class);
        when(existingIntent.getStatus()).thenReturn("requires_payment_method");
        when(existingIntent.getClientSecret()).thenReturn("pi_existing_999_secret");

        try (MockedStatic<PaymentIntent> intentStatic = mockStatic(PaymentIntent.class)) {
            intentStatic.when(() -> PaymentIntent.retrieve("pi_existing_999")).thenReturn(existingIntent);

            ResponseEntity<Map<String, String>> response =
                    paymentController.createIntent(10L, "different-tab-key", new UserPrincipal(owner));

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody())
                    .containsEntry("clientSecret", "pi_existing_999_secret")
                    .containsEntry("idempotencyKey", "order-10-attempt-0");

            intentStatic.verify(() -> PaymentIntent.create(any(PaymentIntentCreateParams.class), any(RequestOptions.class)), never());
            verify(orderRepository, never()).save(any());
        }
    }

    @Test
    @DisplayName("STRIPE-09: Clicking Pay again when Stripe PaymentIntent already succeeded must reject instead of double-charging")
    void stripe09_createIntentRejectsWhenExistingStripeIntentAlreadySucceeded() {
        User owner = buildUser(1L);
        Order order = buildPayableOrder(10L, owner, 450L);
        order.setStripePaymentIntentId("pi_already_paid");
        when(orderRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(order));

        PaymentIntent paidIntent = mock(PaymentIntent.class);
        when(paidIntent.getStatus()).thenReturn("succeeded");

        try (MockedStatic<PaymentIntent> intentStatic = mockStatic(PaymentIntent.class)) {
            intentStatic.when(() -> PaymentIntent.retrieve("pi_already_paid")).thenReturn(paidIntent);

            assertThatThrownBy(() -> paymentController.createIntent(10L, null, new UserPrincipal(owner)))
                    .isInstanceOf(OrderOperationException.class)
                    .hasMessageContaining("already paid");

            intentStatic.verify(() -> PaymentIntent.create(any(PaymentIntentCreateParams.class), any(RequestOptions.class)), never());
        }
    }

    @Test
    @DisplayName("STRIPE-10: When previous PaymentIntent was canceled, retry bumps paymentAttempt and generates a fresh Idempotency-Key")
    void stripe10_canceledIntentRotatesIdempotencyKeyForNewAttempt() throws Exception {
        User owner = buildUser(1L);
        Order order = buildPayableOrder(10L, owner, 450L);
        order.setStripePaymentIntentId("pi_canceled_old");
        order.setPaymentAttempt(0);
        order.setPaymentIdempotencyKey("order-10-attempt-0");
        when(orderRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(order));

        PaymentIntent canceledIntent = mock(PaymentIntent.class);
        when(canceledIntent.getStatus()).thenReturn("canceled");

        PaymentIntent freshIntent = mock(PaymentIntent.class);
        when(freshIntent.getId()).thenReturn("pi_fresh_new");
        when(freshIntent.getClientSecret()).thenReturn("pi_fresh_new_secret");

        try (MockedStatic<PaymentIntent> intentStatic = mockStatic(PaymentIntent.class)) {
            intentStatic.when(() -> PaymentIntent.retrieve("pi_canceled_old")).thenReturn(canceledIntent);
            ArgumentCaptor<RequestOptions> optionsCaptor = ArgumentCaptor.forClass(RequestOptions.class);
            intentStatic.when(() -> PaymentIntent.create(any(PaymentIntentCreateParams.class), optionsCaptor.capture()))
                    .thenReturn(freshIntent);

            ResponseEntity<Map<String, String>> response =
                    paymentController.createIntent(10L, null, new UserPrincipal(owner));

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(optionsCaptor.getValue().getIdempotencyKey()).isEqualTo("order-10-attempt-1");
            assertThat(order.getPaymentAttempt()).isEqualTo(1);
            assertThat(order.getStripePaymentIntentId()).isEqualTo("pi_fresh_new");
        }
    }

    @Test
    @DisplayName("STRIPE-04: Webhook rejects invalid Stripe-Signature with 400 Bad Request")
    void stripe04_webhookRejectsInvalidSignature() throws Exception {
        MockHttpServletRequest request = buildWebhookRequest("{\"id\":\"evt_bad\"}", "t=123,v1=forged");

        try (MockedStatic<Webhook> webhookStatic = mockStatic(Webhook.class)) {
            webhookStatic.when(() -> Webhook.constructEvent(any(), eq("t=123,v1=forged"), eq(TEST_WEBHOOK_SECRET)))
                    .thenThrow(new SignatureVerificationException("Invalid signature", "t=123,v1=forged"));

            ResponseEntity<String> response = paymentController.handleWebhook(request);

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(response.getBody()).contains("Invalid signature");
            verifyNoInteractions(orderRepository);
        }
    }

    @Test
    @DisplayName("STRIPE-05: payment_intent.succeeded confirms CREATED order and sets PaymentStatus.SUCCESS")
    void stripe05_webhookSuccessConfirmsOrder() throws Exception {
        Order order = buildPayableOrder(10L, buildUser(1L), 300L);
        order.setStripePaymentIntentId("pi_ok_1");
        order.setPaymentStatus(PaymentStatus.PENDING);

        when(orderRepository.findByStripePaymentIntentId("pi_ok_1")).thenReturn(Optional.of(order));

        Event event = mockStripeEvent("evt_1", "payment_intent.succeeded", "pi_ok_1");
        MockHttpServletRequest request = buildWebhookRequest("{}", "valid_sig");

        try (MockedStatic<Webhook> webhookStatic = mockStatic(Webhook.class)) {
            webhookStatic.when(() -> Webhook.constructEvent("{}", "valid_sig", TEST_WEBHOOK_SECRET))
                    .thenReturn(event);

            ResponseEntity<String> response = paymentController.handleWebhook(request);

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(order.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
            assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.SUCCESS);
            verify(orderRepository).save(order);
        }
    }

    @Test
    @DisplayName("STRIPE-06: Duplicate payment_intent.succeeded webhook is idempotent (no double-save)")
    void stripe06_duplicateSuccessWebhookIsIdempotent() throws Exception {
        Order order = buildPayableOrder(10L, buildUser(1L), 300L);
        order.setStripePaymentIntentId("pi_dup_1");
        order.setStatus(OrderStatus.CONFIRMED);
        order.setPaymentStatus(PaymentStatus.SUCCESS);

        when(orderRepository.findByStripePaymentIntentId("pi_dup_1")).thenReturn(Optional.of(order));

        Event event = mockStripeEvent("evt_dup", "payment_intent.succeeded", "pi_dup_1");
        MockHttpServletRequest request = buildWebhookRequest("{}", "valid_sig");

        try (MockedStatic<Webhook> webhookStatic = mockStatic(Webhook.class)) {
            webhookStatic.when(() -> Webhook.constructEvent("{}", "valid_sig", TEST_WEBHOOK_SECRET))
                    .thenReturn(event);

            ResponseEntity<String> response = paymentController.handleWebhook(request);

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            verify(orderRepository, never()).save(any());
        }
    }

    @Test
    @DisplayName("STRIPE-07: Late payment_intent.succeeded for already CANCELED order does NOT revert status to CONFIRMED")
    void stripe07_lateSuccessWebhookDoesNotReviveCanceledOrder() throws Exception {
        Order order = buildPayableOrder(10L, buildUser(1L), 300L);
        order.setStripePaymentIntentId("pi_late_1");
        order.setStatus(OrderStatus.CANCELED);
        order.setPaymentStatus(PaymentStatus.PENDING);

        when(orderRepository.findByStripePaymentIntentId("pi_late_1")).thenReturn(Optional.of(order));

        Event event = mockStripeEvent("evt_late", "payment_intent.succeeded", "pi_late_1");
        MockHttpServletRequest request = buildWebhookRequest("{}", "valid_sig");

        try (MockedStatic<Webhook> webhookStatic = mockStatic(Webhook.class)) {
            webhookStatic.when(() -> Webhook.constructEvent("{}", "valid_sig", TEST_WEBHOOK_SECRET))
                    .thenReturn(event);

            ResponseEntity<String> response = paymentController.handleWebhook(request);

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELED);
            verify(orderRepository, never()).save(any());
        }
    }

    @Test
    @DisplayName("STRIPE-08: Out-of-order payment_intent.payment_failed after SUCCESS must NOT downgrade PaymentStatus to FAILED")
    void stripe08_outOfOrderFailureWebhookMustNotDowngradeAlreadySucceededOrder() throws Exception {
        Order order = buildPayableOrder(10L, buildUser(1L), 300L);
        order.setStripePaymentIntentId("pi_race_1");
        order.setStatus(OrderStatus.CONFIRMED);
        order.setPaymentStatus(PaymentStatus.SUCCESS);

        when(orderRepository.findByStripePaymentIntentId("pi_race_1")).thenReturn(Optional.of(order));

        Event event = mockStripeEvent("evt_fail_late", "payment_intent.payment_failed", "pi_race_1");
        MockHttpServletRequest request = buildWebhookRequest("{}", "valid_sig");

        try (MockedStatic<Webhook> webhookStatic = mockStatic(Webhook.class)) {
            webhookStatic.when(() -> Webhook.constructEvent("{}", "valid_sig", TEST_WEBHOOK_SECRET))
                    .thenReturn(event);

            ResponseEntity<String> response = paymentController.handleWebhook(request);

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(order.getPaymentStatus())
                    .as("An already SUCCESS payment must not be overwritten to FAILED by a delayed/out-of-order failure event")
                    .isEqualTo(PaymentStatus.SUCCESS);
            verify(orderRepository, never()).save(any());
        }
    }

    private User buildUser(Long id) {
        User u = new User();
        u.setUserId(id);
        u.setRole(UserRole.CUSTOMER);
        u.setUserMail("user" + id + "@fungry.test");
        return u;
    }

    private Order buildPayableOrder(Long id, User user, Long amount) {
        Order o = new Order();
        o.setOrderId(id);
        o.setUser(user);
        o.setAmount(amount);
        o.setStatus(OrderStatus.CREATED);
        o.setPaymentStatus(PaymentStatus.PENDING);
        o.setAddress(new Address());
        return o;
    }

    private MockHttpServletRequest buildWebhookRequest(String body, String signature) {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setContent(body.getBytes(StandardCharsets.UTF_8));
        req.addHeader("Stripe-Signature", signature);
        return req;
    }

    private Event mockStripeEvent(String eventId, String type, String paymentIntentId) {
        PaymentIntent intent = mock(PaymentIntent.class);
        when(intent.getId()).thenReturn(paymentIntentId);

        EventDataObjectDeserializer deserializer = mock(EventDataObjectDeserializer.class);
        when(deserializer.getObject()).thenReturn(Optional.of(intent));

        Event event = mock(Event.class);
        when(event.getType()).thenReturn(type);
        when(event.getDataObjectDeserializer()).thenReturn(deserializer);
        return event;
    }
}
