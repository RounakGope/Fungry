package com.fung.fungry.auth;

import com.fung.fungry.Model.User;
import com.fung.fungry.ModelDTO.UserCreateDTO;
import com.fung.fungry.Repository.CartRepository;
import com.fung.fungry.Repository.OrderRepository;
import com.fung.fungry.Repository.UserRepository;
import com.fung.fungry.Service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Infrastructure fault-tolerance (Redis outage, PostgreSQL failure, transaction
 * atomicity) and race-condition concurrency tests for Registration & Login.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthFaultToleranceAndConcurrencyTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoSpyBean
    private UserRepository userRepository;

    @Autowired
    private CartRepository cartRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private UserService userService;

    @BeforeEach
    void resetMocksAndDatabase() {
        Mockito.reset(userRepository);
        orderRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("FT-01: Redis outage (127.0.0.1:6399 unreachable) falls back cleanly to DB for post-login cached endpoints")
    void ft01_redisOutageFallsBackToDatabaseForCachedRoleAndProfileReads() throws Exception {
        mockMvc.perform(post("/api-v2.0/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userName": "ResilientUser",
                                  "userEmail": "resilient@fungry.test",
                                  "phoneNumber": "9876543210",
                                  "password": "StrongPassword123"
                                }
                                """))
                .andExpect(status().isCreated());

        MvcResult loginResult = mockMvc.perform(post("/api-v2.0/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userEmail": "resilient@fungry.test",
                                  "password": "StrongPassword123"
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn();

        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);
        assertThat(session).isNotNull();

        // Both /users/userRole and /users/fetch are @Cacheable in UserServiceIMPL.
        // With Redis unreachable, RedisConfig.errorHandler() must catch cache GET/PUT failures and serve from DB.
        for (int attempt = 1; attempt <= 2; attempt++) {
            mockMvc.perform(get("/api-v2.0/users/userRole").session(session))
                    .andExpect(status().isOk())
                    .andExpect(content().string("\"CUSTOMER\""));

            mockMvc.perform(get("/api-v2.0/users/fetch").session(session))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.userEmail").value("resilient@fungry.test"));
        }
    }

    @Test
    @DisplayName("FT-03: Database outage during signup must return structured 503 ErrorResponse JSON (not uncaught exception)")
    void ft03_databaseOutageShouldReturnStructured503ErrorJson() throws Exception {
        Mockito.doThrow(new DataAccessResourceFailureException("Simulated PostgreSQL connection drop"))
                .when(userRepository).findByUserMail(anyString());

        mockMvc.perform(post("/api-v2.0/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userName": "DbDownUser",
                                  "userEmail": "dbdown@fungry.test",
                                  "phoneNumber": "9876543210",
                                  "password": "StrongPassword123"
                                }
                                """))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").exists())
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    @DisplayName("FT-06: Transactional atomicity rolls back User and Cart if persistence fails midway")
    void ft06_transactionalRollbackLeavesZeroOrphanUsersOrCarts() {
        Mockito.doThrow(new DataAccessResourceFailureException("Simulated write failure on save"))
                .when(userRepository).save(any(User.class));

        UserCreateDTO dto = new UserCreateDTO();
        dto.setUserName("RollbackUser");
        dto.setUserEmail("rollback@fungry.test");
        dto.setPhoneNumber("9876543210");
        dto.setPassword("StrongPassword123");

        assertThatThrownBy(() -> userService.addUser(dto))
                .isInstanceOf(DataAccessResourceFailureException.class);

        Mockito.reset(userRepository);
        assertThat(userRepository.count()).isZero();
        assertThat(cartRepository.count()).isZero();
    }

    @Test
    @DisplayName("CON-01: 10 concurrent signups for the same email must yield 1x 201 Created and 9x 409 Conflict (zero 500s)")
    void con01_concurrentDuplicateSignupsShouldNotLeak500Errors() throws Exception {
        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch readyLatch = new CountDownLatch(threads);
        CountDownLatch startGun = new CountDownLatch(1);

        AtomicInteger created201 = new AtomicInteger();
        AtomicInteger conflict409 = new AtomicInteger();
        AtomicInteger unexpectedOr500 = new AtomicInteger();
        List<String> failureDetails = new CopyOnWriteArrayList<>();

        String payload = """
                {
                  "userName": "RaceUser",
                  "userEmail": "race@fungry.test",
                  "phoneNumber": "9876543210",
                  "password": "StrongPassword123"
                }
                """;

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                readyLatch.countDown();
                try {
                    startGun.await(5, TimeUnit.SECONDS);
                    int status = mockMvc.perform(post("/api-v2.0/users")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(payload))
                            .andReturn()
                            .getResponse()
                            .getStatus();

                    if (status == 201) {
                        created201.incrementAndGet();
                    } else if (status == 409) {
                        conflict409.incrementAndGet();
                    } else {
                        unexpectedOr500.incrementAndGet();
                        failureDetails.add("Unexpected HTTP status: " + status);
                    }
                } catch (Exception ex) {
                    unexpectedOr500.incrementAndGet();
                    failureDetails.add("Unhandled exception: " + ex.getClass().getSimpleName() + " -> " + ex.getMessage());
                }
            }));
        }

        readyLatch.await(5, TimeUnit.SECONDS);
        startGun.countDown();
        for (Future<?> f : futures) {
            f.get(15, TimeUnit.SECONDS);
        }
        pool.shutdownNow();

        assertThat(userRepository.count()).isEqualTo(1);
        assertThat(created201.get()).as("Exactly one thread should create the user").isEqualTo(1);
        assertThat(unexpectedOr500.get())
                .as("Concurrent duplicate signups should map DB unique violations to 409, not 500/exceptions: %s", failureDetails)
                .isZero();
        assertThat(conflict409.get()).isEqualTo(threads - 1);
    }
}
