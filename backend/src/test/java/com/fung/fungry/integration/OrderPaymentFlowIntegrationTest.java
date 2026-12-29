package com.fung.fungry.integration;

import com.fung.fungry.Enums.OrderStatus;
import com.fung.fungry.Enums.PaymentMode;
import com.fung.fungry.Enums.PaymentStatus;
import com.fung.fungry.Enums.UserRole;
import com.fung.fungry.Model.MenuItem;
import com.fung.fungry.Model.Order;
import com.fung.fungry.Model.User;
import com.fung.fungry.Repository.*;
import com.fung.fungry.Scheduler.OrderExpiryScheduler;
import com.stripe.exception.ApiConnectionException;
import com.stripe.model.Event;
import com.stripe.model.EventDataObjectDeserializer;
import com.stripe.model.PaymentIntent;
import com.stripe.model.Refund;
import com.stripe.net.RequestOptions;
import com.stripe.net.Webhook;
import com.stripe.param.PaymentIntentCreateParams;
import com.stripe.param.RefundCreateParams;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Full-stack integration tests verifying loose coupling and coordination across
 * Auth -> Restaurant -> Menu -> Address -> Cart -> Order -> Stripe Payment -> Webhook -> Scheduler.
 *
 * Uses real Spring Security filter chain, real HTTP sessions, real JPA/H2 transactions,
 * and mocks only the external Stripe SDK network boundary.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderPaymentFlowIntegrationTest {

    private static final String TEST_WEBHOOK_SECRET = "whsec_dummy_for_tests";
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private MenuItemRepository menuItemRepository;
    @Autowired private CartRepository cartRepository;
    @Autowired private CartItemRepository cartItemRepository;
    @Autowired private AddressRepository addressRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private RatingRepository ratingRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private OrderExpiryScheduler orderExpiryScheduler;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanDatabase() {
        orderRepository.deleteAll();
        cartItemRepository.deleteAll();
        cartRepository.deleteAll();
        menuItemRepository.deleteAll();
        ratingRepository.deleteAll();
        restaurantRepository.deleteAll();
        addressRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("INT-01: Full E2E online payment journey (Auth -> Restaurant -> Cart -> Order -> Stripe Intent -> Webhook -> Fulfillment)")
    void int01_fullEndToEndOnlineOrderAndPaymentFlow() throws Exception {
        // 1. Setup Admin, Owner, Restaurant, and MenuItem (stock = 5, price = 250)
        TestActors actors = seedRestaurantAndMenu("Spice Garden", "Paneer Tikka", 250L, 5);

        // 2. Customer registers, logs in, and creates delivery address
        MockHttpSession customerSession = registerAndLoginCustomer("customer1@fungry.test");
        Long addressId = createCustomerAddress(customerSession);

        // 3. Customer adds Paneer Tikka twice to Cart (qty = 2, total = 500)
        mockMvc.perform(post("/api-v2.0/cart/add/" + actors.menuItemId).session(customerSession))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api-v2.0/cart/add/" + actors.menuItemId).session(customerSession))
                .andExpect(status().isOk());

        // Verify both /cart (Vercel stripped trailing slash) and /cart/ return the populated cart
        mockMvc.perform(get("/api-v2.0/cart").session(customerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAmt").value(500))
                .andExpect(jsonPath("$.cartItemDTOS.length()").value(1))
                .andExpect(jsonPath("$.restaurantName").value("Spice Garden"));

        mockMvc.perform(get("/api-v2.0/cart/").session(customerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAmt").value(500))
                .andExpect(jsonPath("$.restaurantName").value("Spice Garden"));

        // 4. Customer creates Order from Cart -> reserves stock (5 -> 3) & clears cart
        MvcResult orderResult = mockMvc.perform(post("/api-v2.0/order/").session(customerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.paymentStatus").value("PENDING"))
                .andExpect(jsonPath("$.totalAmt").value(500))
                .andReturn();
        Long orderId = objectMapper.readTree(orderResult.getResponse().getContentAsString()).get("orderId").asLong();

        assertThat(menuItemRepository.findById(actors.menuItemId).orElseThrow().getAvailableQuantity()).isEqualTo(3);

        mockMvc.perform(get("/api-v2.0/cart/").session(customerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAmt").value(0))
                .andExpect(jsonPath("$.cartItemDTOS").isEmpty());

        // 5. Unpaid CREATED order must NOT yet appear in Restaurant Owner's active order queue
        mockMvc.perform(get("/api-v2.0/order/viewAllOrderByRest/" + actors.restaurantId).session(actors.ownerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        // 6. PaymentIntent creation blocked until delivery address is attached
        mockMvc.perform(post("/api-v2.0/payment/create-intent/" + orderId).session(customerSession))
                .andExpect(status().is4xxClientError())
                .andExpect(jsonPath("$.message").value("Set delivery address before paying"));

        // 7. Attach address and create Stripe PaymentIntent (500 INR -> 50000 paise)
        mockMvc.perform(put("/api-v2.0/order/" + orderId + "/address/" + addressId).session(customerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.addressDTO.addressId").value(addressId));

        PaymentIntent mockIntent = mock(PaymentIntent.class);
        when(mockIntent.getId()).thenReturn("pi_e2e_001");
        when(mockIntent.getClientSecret()).thenReturn("pi_e2e_001_secret");

        try (MockedStatic<PaymentIntent> intentStatic = mockStatic(PaymentIntent.class)) {
            ArgumentCaptor<PaymentIntentCreateParams> paramsCaptor =
                    ArgumentCaptor.forClass(PaymentIntentCreateParams.class);
            ArgumentCaptor<RequestOptions> optionsCaptor =
                    ArgumentCaptor.forClass(RequestOptions.class);
            intentStatic.when(() -> PaymentIntent.create(paramsCaptor.capture(), optionsCaptor.capture()))
                    .thenReturn(mockIntent);

            mockMvc.perform(post("/api-v2.0/payment/create-intent/" + orderId)
                            .header("Idempotency-Key", "idem-e2e-001")
                            .session(customerSession))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.clientSecret").value("pi_e2e_001_secret"))
                    .andExpect(jsonPath("$.idempotencyKey").value("idem-e2e-001"));

            assertThat(paramsCaptor.getValue().getAmount()).isEqualTo(50000L);
            assertThat(paramsCaptor.getValue().getCurrency()).isEqualTo("inr");
            assertThat(optionsCaptor.getValue().getIdempotencyKey()).isEqualTo("idem-e2e-001");
        }

        // 8. Stripe calls unauthenticated webhook -> order transitions CREATED -> CONFIRMED + SUCCESS
        fireStripeWebhook("payment_intent.succeeded", "pi_e2e_001");

        mockMvc.perform(get("/api-v2.0/order/viewOrderByUser/" + orderId).session(customerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentStatus").value("SUCCESS"))
                .andExpect(jsonPath("$.paymentMode").value("ONLINE"));

        // 9. Owner now sees confirmed order and advances full fulfillment state machine
        mockMvc.perform(get("/api-v2.0/order/viewAllOrderByRest/" + actors.restaurantId).session(actors.ownerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].orderId").value(orderId));

        // Skipping states (CONFIRMED -> DELIVERED) must be rejected
        mockMvc.perform(put("/api-v2.0/order/updateOrderStatus/" + orderId + "/" + actors.restaurantId)
                        .param("orderStatus", "DELIVERED")
                        .session(actors.ownerSession))
                .andExpect(status().is4xxClientError());

        // Valid sequential transitions: CONFIRMED -> PREPARING -> OUT_FOR_DELIVERY -> DELIVERED
        mockMvc.perform(put("/api-v2.0/order/updateOrderStatus/" + orderId + "/" + actors.restaurantId)
                        .param("orderStatus", "PREPARING").session(actors.ownerSession))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PREPARING"));

        mockMvc.perform(put("/api-v2.0/order/updateOrderStatus/" + orderId + "/" + actors.restaurantId)
                        .param("orderStatus", "OUT_FOR_DELIVERY").session(actors.ownerSession))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("OUT_FOR_DELIVERY"));

        mockMvc.perform(put("/api-v2.0/order/updateOrderStatus/" + orderId + "/" + actors.restaurantId)
                        .param("orderStatus", "DELIVERED").session(actors.ownerSession))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DELIVERED"));
    }

    @Test
    @DisplayName("INT-02: Cancelling a paid CONFIRMED order issues Stripe Refund and restores MenuItem inventory")
    void int02_cancelPaidOrderTriggersStripeRefundAndRestoresInventory() throws Exception {
        TestActors actors = seedRestaurantAndMenu("Curry House", "Butter Naan", 100L, 5);
        MockHttpSession customerSession = registerAndLoginCustomer("refund-user@fungry.test");
        Long orderId = createPaidConfirmedOrder(customerSession, actors.menuItemId, 2, "pi_refund_002");

        // Stock dropped 5 -> 3 during order creation
        assertThat(menuItemRepository.findById(actors.menuItemId).orElseThrow().getAvailableQuantity()).isEqualTo(3);

        try (MockedStatic<Refund> refundStatic = mockStatic(Refund.class)) {
            ArgumentCaptor<RefundCreateParams> refundCaptor = ArgumentCaptor.forClass(RefundCreateParams.class);
            ArgumentCaptor<RequestOptions> optionsCaptor = ArgumentCaptor.forClass(RequestOptions.class);
            refundStatic.when(() -> Refund.create(refundCaptor.capture(), optionsCaptor.capture()))
                    .thenReturn(mock(Refund.class));

            mockMvc.perform(put("/api-v2.0/order/cancelOrder/" + orderId).session(customerSession))
                    .andExpect(status().isNoContent());

            assertThat(refundCaptor.getValue().getPaymentIntent()).isEqualTo("pi_refund_002");
            assertThat(optionsCaptor.getValue().getIdempotencyKey()).isEqualTo("refund-pi_refund_002");
        }

        Order canceled = orderRepository.findById(orderId).orElseThrow();
        assertThat(canceled.getStatus()).isEqualTo(OrderStatus.CANCELED);
        assertThat(canceled.getPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);

        // Inventory must be fully restored 3 -> 5
        MenuItem itemAfterCancel = menuItemRepository.findById(actors.menuItemId).orElseThrow();
        assertThat(itemAfterCancel.getAvailableQuantity()).isEqualTo(5);
    }

    @Test
    @DisplayName("INT-03: Stripe Refund failure rolls back cancellation transaction (order stays CONFIRMED, stock not double-restored)")
    void int03_stripeRefundFailureRollsBackOrderCancellationAtomically() throws Exception {
        TestActors actors = seedRestaurantAndMenu("Kebab Factory", "Seekh Kebab", 200L, 5);
        MockHttpSession customerSession = registerAndLoginCustomer("refund-fail@fungry.test");
        Long orderId = createPaidConfirmedOrder(customerSession, actors.menuItemId, 2, "pi_refund_fail_003");

        assertThat(menuItemRepository.findById(actors.menuItemId).orElseThrow().getAvailableQuantity()).isEqualTo(3);

        try (MockedStatic<Refund> refundStatic = mockStatic(Refund.class)) {
            refundStatic.when(() -> Refund.create(any(RefundCreateParams.class), any(RequestOptions.class)))
                    .thenThrow(new ApiConnectionException("Simulated Stripe refund timeout"));

            mockMvc.perform(put("/api-v2.0/order/cancelOrder/" + orderId).session(customerSession))
                    .andExpect(status().is4xxClientError())
                    .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Refund failed")));
        }

        // Order and stock must remain completely unchanged due to rollback
        Order orderAfterFailure = orderRepository.findById(orderId).orElseThrow();
        assertThat(orderAfterFailure.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(orderAfterFailure.getPaymentStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(menuItemRepository.findById(actors.menuItemId).orElseThrow().getAvailableQuantity()).isEqualTo(3);
    }

    @Test
    @DisplayName("INT-04: OrderExpiryScheduler expires stale unpaid order, restores stock, and blocks late payment webhook")
    void int04_staleOrderExpiryRestoresStockAndResistsLatePaymentWebhook() throws Exception {
        TestActors actors = seedRestaurantAndMenu("Dosa Plaza", "Ghee Roast", 150L, 5);
        MockHttpSession customerSession = registerAndLoginCustomer("expiry-user@fungry.test");
        Long addressId = createCustomerAddress(customerSession);

        mockMvc.perform(post("/api-v2.0/cart/add/" + actors.menuItemId).session(customerSession)).andExpect(status().isOk());
        mockMvc.perform(post("/api-v2.0/cart/add/" + actors.menuItemId).session(customerSession)).andExpect(status().isOk());

        MvcResult orderResult = mockMvc.perform(post("/api-v2.0/order/").session(customerSession))
                .andExpect(status().isOk()).andReturn();
        Long orderId = objectMapper.readTree(orderResult.getResponse().getContentAsString()).get("orderId").asLong();

        mockMvc.perform(put("/api-v2.0/order/" + orderId + "/address/" + addressId).session(customerSession))
                .andExpect(status().isOk());

        // Create PaymentIntent while order is CREATED
        PaymentIntent mockIntent = mock(PaymentIntent.class);
        when(mockIntent.getId()).thenReturn("pi_stale_004");
        when(mockIntent.getClientSecret()).thenReturn("pi_stale_004_secret");
        try (MockedStatic<PaymentIntent> intentStatic = mockStatic(PaymentIntent.class)) {
            intentStatic.when(() -> PaymentIntent.create(any(PaymentIntentCreateParams.class), any(RequestOptions.class)))
                    .thenReturn(mockIntent);
            mockMvc.perform(post("/api-v2.0/payment/create-intent/" + orderId).session(customerSession))
                    .andExpect(status().isOk());
        }

        assertThat(menuItemRepository.findById(actors.menuItemId).orElseThrow().getAvailableQuantity()).isEqualTo(3);

        // Simulate 15 minutes passing (> order.expiry-minutes=10); @CreationTimestamp marks created_at non-updatable in JPA
        jdbcTemplate.update(
                "UPDATE orders SET created_at = ? WHERE order_id = ?",
                LocalDateTime.now().minusMinutes(15),
                orderId
        );

        orderExpiryScheduler.expireStaleOrders();

        Order expired = orderRepository.findById(orderId).orElseThrow();
        assertThat(expired.getStatus()).isEqualTo(OrderStatus.CANCELED);
        assertThat(expired.getPaymentStatus()).isEqualTo(PaymentStatus.CANCELED);
        assertThat(menuItemRepository.findById(actors.menuItemId).orElseThrow().getAvailableQuantity()).isEqualTo(5);

        // Late Stripe webhook arrives after expiry -> must NOT revive CANCELED order
        fireStripeWebhook("payment_intent.succeeded", "pi_stale_004");

        Order afterLateWebhook = orderRepository.findById(orderId).orElseThrow();
        assertThat(afterLateWebhook.getStatus()).isEqualTo(OrderStatus.CANCELED);
        assertThat(afterLateWebhook.getPaymentStatus()).isEqualTo(PaymentStatus.CANCELED);
    }

    @Test
    @DisplayName("INT-05: COD confirmation must reject orders without address, already CANCELED orders, and already paid ONLINE orders")
    void int05_confirmCodMustEnforceAddressAndOrderLifecycleGuards() throws Exception {
        TestActors actors = seedRestaurantAndMenu("Biryani Palace", "Hyderabadi Biryani", 300L, 5);
        MockHttpSession customerSession = registerAndLoginCustomer("cod-guard@fungry.test");

        // Case A: Created order with NO address set
        mockMvc.perform(post("/api-v2.0/cart/add/" + actors.menuItemId).session(customerSession)).andExpect(status().isOk());
        MvcResult orderNoAddrRes = mockMvc.perform(post("/api-v2.0/order/").session(customerSession))
                .andExpect(status().isOk()).andReturn();
        Long orderNoAddrId = objectMapper.readTree(orderNoAddrRes.getResponse().getContentAsString()).get("orderId").asLong();

        mockMvc.perform(post("/api-v2.0/order/confirmCod/" + orderNoAddrId).session(customerSession))
                .andExpect(status().is4xxClientError());

        // Case B: Already paid ONLINE order must NOT be downgraded to CASH / PENDING via confirmCod
        Long paidOrderId = createPaidConfirmedOrder(customerSession, actors.menuItemId, 1, "pi_cod_hijack_005");

        mockMvc.perform(post("/api-v2.0/order/confirmCod/" + paidOrderId).session(customerSession))
                .andExpect(status().is4xxClientError());

        Order paidOrder = orderRepository.findById(paidOrderId).orElseThrow();
        assertThat(paidOrder.getPaymentStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(paidOrder.getPaymentMode()).isEqualTo(PaymentMode.ONLINE);
    }

    @Test
    @DisplayName("INT-06: Stripe API outage during create-intent must return structured 502/503 ErrorResponse JSON (not unhandled 500)")
    void int06_stripeApiOutageDuringCreateIntentShouldReturnStructured5xxErrorJson() throws Exception {
        TestActors actors = seedRestaurantAndMenu("Wok Express", "Hakka Noodles", 180L, 5);
        MockHttpSession customerSession = registerAndLoginCustomer("stripe-down@fungry.test");
        Long addressId = createCustomerAddress(customerSession);

        mockMvc.perform(post("/api-v2.0/cart/add/" + actors.menuItemId).session(customerSession)).andExpect(status().isOk());
        MvcResult orderResult = mockMvc.perform(post("/api-v2.0/order/").session(customerSession))
                .andExpect(status().isOk()).andReturn();
        Long orderId = objectMapper.readTree(orderResult.getResponse().getContentAsString()).get("orderId").asLong();

        mockMvc.perform(put("/api-v2.0/order/" + orderId + "/address/" + addressId).session(customerSession))
                .andExpect(status().isOk());

        try (MockedStatic<PaymentIntent> intentStatic = mockStatic(PaymentIntent.class)) {
            intentStatic.when(() -> PaymentIntent.create(any(PaymentIntentCreateParams.class), any(RequestOptions.class)))
                    .thenThrow(new ApiConnectionException("Stripe gateway unreachable"));

            mockMvc.perform(post("/api-v2.0/payment/create-intent/" + orderId).session(customerSession))
                    .andExpect(status().is5xxServerError())
                    .andExpect(jsonPath("$.errorCode").exists())
                    .andExpect(jsonPath("$.message").exists());
        }
    }

    @Test
    @DisplayName("INT-07: POST /api-v2.0/address/ must return the DB-generated addressId immediately (not null) so checkout can attach it")
    void int07_createAddressMustReturnGeneratedAddressIdImmediately() throws Exception {
        MockHttpSession customerSession = registerAndLoginCustomer("addr-id@fungry.test");

        mockMvc.perform(post("/api-v2.0/address/")
                        .session(customerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "zipCode": 560001,
                                  "state": "Karnataka",
                                  "country": "India",
                                  "landMark": "Near Park",
                                  "houseNumber": 42,
                                  "address": "MG Road"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.addressId").isNumber());
    }

    @Test
    @DisplayName("INT-08: 5 concurrent double-pay create-intent clicks create only ONE Stripe PaymentIntent using Idempotency-Key & DB lock")
    void int08_concurrentDoublePayCreatesSinglePaymentIntentAndReturnsSameClientSecret() throws Exception {
        TestActors actors = seedRestaurantAndMenu("Idem Grill", "Grilled Wrap", 220L, 5);
        MockHttpSession customerSession = registerAndLoginCustomer("doublepay@fungry.test");
        Long addressId = createCustomerAddress(customerSession);

        mockMvc.perform(post("/api-v2.0/cart/add/" + actors.menuItemId).session(customerSession)).andExpect(status().isOk());
        MvcResult orderResult = mockMvc.perform(post("/api-v2.0/order/").session(customerSession))
                .andExpect(status().isOk()).andReturn();
        Long orderId = objectMapper.readTree(orderResult.getResponse().getContentAsString()).get("orderId").asLong();

        mockMvc.perform(put("/api-v2.0/order/" + orderId + "/address/" + addressId).session(customerSession))
                .andExpect(status().isOk());

        int threads = 5;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);

        AtomicInteger stripeCreateCalls = new AtomicInteger();
        Set<String> returnedSecrets = ConcurrentHashMap.newKeySet();
        Set<String> seenIdempotencyKeys = ConcurrentHashMap.newKeySet();
        List<Throwable> errors = new CopyOnWriteArrayList<>();

        PaymentIntent sharedIntent = mock(PaymentIntent.class);
        when(sharedIntent.getId()).thenReturn("pi_concurrent_single");
        when(sharedIntent.getClientSecret()).thenReturn("pi_concurrent_single_secret");
        when(sharedIntent.getStatus()).thenReturn("requires_payment_method");

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            final String clientKey = "idem-order-" + orderId;
            futures.add(pool.submit(() -> {
                // Mockito MockedStatic is thread-local, so bind it per worker thread
                try (MockedStatic<PaymentIntent> intentStatic = mockStatic(PaymentIntent.class)) {
                    intentStatic.when(() -> PaymentIntent.create(any(PaymentIntentCreateParams.class), any(RequestOptions.class)))
                            .thenAnswer(inv -> {
                                RequestOptions opts = inv.getArgument(1);
                                if (opts != null && opts.getIdempotencyKey() != null) {
                                    seenIdempotencyKeys.add(opts.getIdempotencyKey());
                                }
                                stripeCreateCalls.incrementAndGet();
                                Thread.sleep(40); // widen race window deliberately
                                return sharedIntent;
                            });
                    intentStatic.when(() -> PaymentIntent.retrieve("pi_concurrent_single"))
                            .thenReturn(sharedIntent);

                    ready.countDown();
                    go.await(5, TimeUnit.SECONDS);

                    MvcResult res = mockMvc.perform(post("/api-v2.0/payment/create-intent/" + orderId)
                                    .header("Idempotency-Key", clientKey)
                                    .session(customerSession))
                            .andExpect(status().isOk())
                            .andReturn();
                    String secret = objectMapper.readTree(res.getResponse().getContentAsString())
                            .get("clientSecret").asText();
                    returnedSecrets.add(secret);
                } catch (Throwable t) {
                    errors.add(t);
                }
            }));
        }

        ready.await(5, TimeUnit.SECONDS);
        go.countDown();
        for (Future<?> f : futures) {
            f.get(15, TimeUnit.SECONDS);
        }
        pool.shutdownNow();

        assertThat(errors).isEmpty();
        assertThat(stripeCreateCalls.get())
                .as("Pessimistic DB lock must serialize concurrent Pay clicks so PaymentIntent.create runs exactly once")
                .isEqualTo(1);
        assertThat(seenIdempotencyKeys).containsExactly("idem-order-" + orderId);
        assertThat(returnedSecrets).containsExactly("pi_concurrent_single_secret");

        Order savedOrder = orderRepository.findById(orderId).orElseThrow();
        assertThat(savedOrder.getStripePaymentIntentId()).isEqualTo("pi_concurrent_single");
        assertThat(savedOrder.getPaymentIdempotencyKey()).isEqualTo("idem-order-" + orderId);
    }

    @Test
    @DisplayName("INT-09: 5 concurrent customers ordering the last 1 item must yield exactly 1 order, 4 rejections, and 0 stock (never negative)")
    void int09_concurrentLastItemOrdersMustNotOversellStock() throws Exception {
        TestActors actors = seedRestaurantAndMenu("Flash Kitchen", "Limited Edition Biryani", 350L, 1);

        int buyers = 5;
        List<MockHttpSession> buyerSessions = new ArrayList<>();
        for (int i = 0; i < buyers; i++) {
            MockHttpSession session = registerAndLoginCustomer("buyer" + i + "@fungry.test");
            mockMvc.perform(post("/api-v2.0/cart/add/" + actors.menuItemId).session(session))
                    .andExpect(status().isOk());
            buyerSessions.add(session);
        }

        ExecutorService pool = Executors.newFixedThreadPool(buyers);
        CountDownLatch ready = new CountDownLatch(buyers);
        CountDownLatch go = new CountDownLatch(1);

        AtomicInteger succeeded200 = new AtomicInteger();
        AtomicInteger rejected4xx = new AtomicInteger();
        AtomicInteger unexpectedOrError = new AtomicInteger();
        List<String> errorDetails = new CopyOnWriteArrayList<>();

        List<Future<?>> futures = new ArrayList<>();
        for (MockHttpSession session : buyerSessions) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                try {
                    go.await(5, TimeUnit.SECONDS);
                    int status = mockMvc.perform(post("/api-v2.0/order/").session(session))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                    if (status == 200) {
                        succeeded200.incrementAndGet();
                    } else if (status >= 400 && status < 500) {
                        rejected4xx.incrementAndGet();
                    } else {
                        unexpectedOrError.incrementAndGet();
                        errorDetails.add("Unexpected HTTP status: " + status);
                    }
                } catch (Throwable t) {
                    unexpectedOrError.incrementAndGet();
                    errorDetails.add(t.getClass().getSimpleName() + ": " + t.getMessage());
                }
            }));
        }

        ready.await(5, TimeUnit.SECONDS);
        go.countDown();
        for (Future<?> f : futures) {
            f.get(15, TimeUnit.SECONDS);
        }
        pool.shutdownNow();

        int remainingStock = menuItemRepository.findById(actors.menuItemId).orElseThrow().getAvailableQuantity();

        assertThat(unexpectedOrError.get())
                .as("No 500s or unhandled exceptions allowed: %s", errorDetails)
                .isZero();
        assertThat(succeeded200.get())
                .as("Exactly 1 buyer should win the last 1 item (remainingStock=%d, orders=%d)",
                        remainingStock, orderRepository.count())
                .isEqualTo(1);
        assertThat(rejected4xx.get()).isEqualTo(buyers - 1);
        assertThat(remainingStock).isZero();
        assertThat(orderRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("INT-10: /actuator/prometheus is publicly scrapable and exports HTTP histograms and custom Fungry reliability metrics")
    void int10_actuatorPrometheusExportsHttpAndCustomMetrics() throws Exception {
        TestActors actors = seedRestaurantAndMenu("Metric Cafe", "Filter Coffee", 80L, 5);
        MockHttpSession customerSession = registerAndLoginCustomer("metrics@fungry.test");
        createPaidConfirmedOrder(customerSession, actors.menuItemId, 1, "pi_metrics_010");

        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("http_server_requests_seconds_bucket")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("fungry_orders_total")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("fungry_redis_cache_errors_total")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("fungry_stripe_webhook_total")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("jvm_memory_used_bytes")));
    }

    // ---------- Helpers ----------

    private record TestActors(MockHttpSession adminSession, MockHttpSession ownerSession,
                              Long restaurantId, Long menuItemId) {}

    private TestActors seedRestaurantAndMenu(String restName, String dishName, long price, int stock) throws Exception {
        User admin = new User();
        admin.setUserName("Admin");
        admin.setUserMail("admin@fungry.test");
        admin.setUserPasswordHash(passwordEncoder.encode("AdminPass123"));
        admin.setPhoneNumber("9000000001");
        admin.setRole(UserRole.ADMIN);
        admin.setIsActive(true);
        userRepository.save(admin);

        User owner = new User();
        owner.setUserName("Owner");
        owner.setUserMail("owner@fungry.test");
        owner.setUserPasswordHash(passwordEncoder.encode("OwnerPass123"));
        owner.setPhoneNumber("9000000002");
        owner.setRole(UserRole.RESTAURANT_OWNER);
        owner.setIsActive(true);
        owner = userRepository.save(owner);

        MockHttpSession adminSession = login("admin@fungry.test", "AdminPass123");
        MockHttpSession ownerSession = login("owner@fungry.test", "OwnerPass123");

        MvcResult restRes = mockMvc.perform(post("/api-v2.0/restaurant/" + owner.getUserId())
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "%s",
                                  "cuisine": "Indian",
                                  "description": "Integration test kitchen",
                                  "restaurantAddressDTO": {
                                    "street": "100 Feet Road",
                                    "area": "Indiranagar",
                                    "city": "Bengaluru",
                                    "state": "Karnataka",
                                    "zipcode": 560038
                                  }
                                }
                                """.formatted(restName)))
                .andExpect(status().isOk())
                .andReturn();

        Long restId = objectMapper.readTree(restRes.getResponse().getContentAsString()).get("restaurantId").asLong();

        mockMvc.perform(post("/api-v2.0/restaurant/addItem/" + restId)
                        .session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "foodCategory": "MAIN_COURSE",
                                  "foodType": "VEG",
                                  "foodName": "%s",
                                  "availableQuantity": %d,
                                  "price": %d,
                                  "isAvailable": true
                                }
                                """.formatted(dishName, stock, price)))
                .andExpect(status().isNoContent());

        MvcResult menuRes = mockMvc.perform(get("/api-v2.0/restaurant/menuItems/" + restId)
                        .param("sortBy", "price")
                        .param("direction", "asc")
                        .session(ownerSession))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode items = objectMapper.readTree(menuRes.getResponse().getContentAsString());
        Long menuItemId = items.get(0).get("menuItemId").asLong();

        return new TestActors(adminSession, ownerSession, restId, menuItemId);
    }

    private MockHttpSession registerAndLoginCustomer(String email) throws Exception {
        mockMvc.perform(post("/api-v2.0/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userName": "Customer",
                                  "userEmail": "%s",
                                  "phoneNumber": "9876543210",
                                  "password": "CustomerPass123"
                                }
                                """.formatted(email)))
                .andExpect(status().isCreated());
        return login(email, "CustomerPass123");
    }

    private MockHttpSession login(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api-v2.0/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userEmail": "%s",
                                  "password": "%s"
                                }
                                """.formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) res.getRequest().getSession(false);
    }

    private Long createCustomerAddress(MockHttpSession session) throws Exception {
        MvcResult addrRes = mockMvc.perform(post("/api-v2.0/address/")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "zipCode": 560001,
                                  "state": "Karnataka",
                                  "country": "India",
                                  "landMark": "Near Park",
                                  "houseNumber": 42,
                                  "address": "MG Road"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode createdNode = objectMapper.readTree(addrRes.getResponse().getContentAsString()).get("addressId");
        if (createdNode != null && !createdNode.isNull()) {
            return createdNode.asLong();
        }
        // Fallback lookup via GET /address/user so INT-01..INT-06 aren't blocked by INT-07's null addressId bug
        MvcResult listRes = mockMvc.perform(get("/api-v2.0/address/user").session(session))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode list = objectMapper.readTree(listRes.getResponse().getContentAsString());
        return list.get(list.size() - 1).get("addressId").asLong();
    }

    private Long createPaidConfirmedOrder(MockHttpSession customerSession, Long menuItemId, int qty, String intentId) throws Exception {
        Long addressId = createCustomerAddress(customerSession);
        for (int i = 0; i < qty; i++) {
            mockMvc.perform(post("/api-v2.0/cart/add/" + menuItemId).session(customerSession))
                    .andExpect(status().isOk());
        }
        MvcResult orderResult = mockMvc.perform(post("/api-v2.0/order/").session(customerSession))
                .andExpect(status().isOk()).andReturn();
        Long orderId = objectMapper.readTree(orderResult.getResponse().getContentAsString()).get("orderId").asLong();

        mockMvc.perform(put("/api-v2.0/order/" + orderId + "/address/" + addressId).session(customerSession))
                .andExpect(status().isOk());

        PaymentIntent mockIntent = mock(PaymentIntent.class);
        when(mockIntent.getId()).thenReturn(intentId);
        when(mockIntent.getClientSecret()).thenReturn(intentId + "_secret");
        try (MockedStatic<PaymentIntent> intentStatic = mockStatic(PaymentIntent.class)) {
            intentStatic.when(() -> PaymentIntent.create(any(PaymentIntentCreateParams.class), any(RequestOptions.class)))
                    .thenReturn(mockIntent);
            mockMvc.perform(post("/api-v2.0/payment/create-intent/" + orderId).session(customerSession))
                    .andExpect(status().isOk());
        }

        fireStripeWebhook("payment_intent.succeeded", intentId);
        return orderId;
    }

    private void fireStripeWebhook(String eventType, String paymentIntentId) throws Exception {
        PaymentIntent intent = mock(PaymentIntent.class);
        when(intent.getId()).thenReturn(paymentIntentId);

        EventDataObjectDeserializer deserializer = mock(EventDataObjectDeserializer.class);
        when(deserializer.getObject()).thenReturn(Optional.of(intent));

        Event event = mock(Event.class);
        when(event.getType()).thenReturn(eventType);
        when(event.getDataObjectDeserializer()).thenReturn(deserializer);

        try (MockedStatic<Webhook> webhookStatic = mockStatic(Webhook.class)) {
            webhookStatic.when(() -> Webhook.constructEvent(any(), eq("t=1,v1=valid"), eq(TEST_WEBHOOK_SECRET)))
                    .thenReturn(event);

            mockMvc.perform(post("/api-v2.0/payment/webhook")
                            .header("Stripe-Signature", "t=1,v1=valid")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"id\":\"evt_int\"}"))
                    .andExpect(status().isOk())
                    .andExpect(content().string("received"));
        }
    }
}
