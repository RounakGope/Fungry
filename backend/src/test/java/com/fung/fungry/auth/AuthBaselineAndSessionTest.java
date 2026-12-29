package com.fung.fungry.auth;

import com.fung.fungry.Enums.UserRole;
import com.fung.fungry.Model.Cart;
import com.fung.fungry.Model.User;
import com.fung.fungry.Repository.CartRepository;
import com.fung.fungry.Repository.OrderRepository;
import com.fung.fungry.Repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Functional baseline, session lifecycle, CORS, privilege-escalation, and
 * session-consistency test suite for Registration & Login.
 *
 * Some tests in this class are expected to FAIL against the current codebase
 * so you can inspect the failure and debug the underlying session/security gap.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthBaselineAndSessionTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CartRepository cartRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void cleanDatabase() {
        orderRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("AUTH-01 & SEC-04: Signup creates active CUSTOMER with BCrypt hash, empty Cart, and no leaked password")
    void auth01_signupCreatesActiveCustomerWithHashedPasswordAndEmptyCart() throws Exception {
        String payload = """
                {
                  "userName": "Rounak",
                  "userEmail": "rounak@fungry.test",
                  "phoneNumber": "9876543210",
                  "password": "StrongPassword123"
                }
                """;

        MvcResult result = mockMvc.perform(post("/api-v2.0/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").isNumber())
                .andExpect(jsonPath("$.userName").value("Rounak"))
                .andExpect(jsonPath("$.userEmail").value("rounak@fungry.test"))
                .andExpect(jsonPath("$.userRole").value("CUSTOMER"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.userPasswordHash").doesNotExist())
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).doesNotContain("StrongPassword123");

        User saved = userRepository.findByUserMail("rounak@fungry.test").orElseThrow();
        assertThat(saved.getIsActive()).isTrue();
        assertThat(saved.getRole()).isEqualTo(UserRole.CUSTOMER);
        assertThat(saved.getUserPasswordHash()).isNotEqualTo("StrongPassword123");
        assertThat(passwordEncoder.matches("StrongPassword123", saved.getUserPasswordHash())).isTrue();

        Cart cart = cartRepository.findByUser_UserId(saved.getUserId()).orElseThrow();
        assertThat(cart.getTotalAmt()).isZero();
    }

    @Test
    @DisplayName("AUTH-02 & AUTH-04: Login persists session across /auth/me and /users/userRole requests")
    void auth02_auth04_loginPersistsSessionAcrossSubsequentAuthenticatedCalls() throws Exception {
        registerTestUser("customer@fungry.test", "StrongPassword123");

        MvcResult loginResult = mockMvc.perform(post("/api-v2.0/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userEmail": "customer@fungry.test",
                                  "password": "StrongPassword123"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userEmail").value("customer@fungry.test"))
                .andExpect(jsonPath("$.userRole").value("CUSTOMER"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.userPasswordHash").doesNotExist())
                .andReturn();

        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);
        assertThat(session).isNotNull();

        mockMvc.perform(get("/api-v2.0/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userEmail").value("customer@fungry.test"));

        mockMvc.perform(get("/api-v2.0/users/userRole").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string("\"CUSTOMER\""));
    }

    @Test
    @DisplayName("AUTH-05: Logout invalidates session so replaying old session returns 401")
    void auth05_logoutInvalidatesSession() throws Exception {
        registerTestUser("logout@fungry.test", "StrongPassword123");
        MockHttpSession session = loginAndGetSession("logout@fungry.test", "StrongPassword123");

        mockMvc.perform(post("/api-v2.0/auth/logout").session(session))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api-v2.0/auth/me").session(session))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api-v2.0/users/fetch").session(session))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("SEC-01: Signup ignores injected ADMIN role fields and strictly assigns CUSTOMER")
    void sec01_signupBlocksRolePrivilegeEscalation() throws Exception {
        mockMvc.perform(post("/api-v2.0/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userName": "SneakyUser",
                                  "userEmail": "sneaky@fungry.test",
                                  "phoneNumber": "9999999999",
                                  "password": "StrongPassword123",
                                  "role": "ADMIN",
                                  "userRole": "ADMIN"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userRole").value("CUSTOMER"));

        User saved = userRepository.findByUserMail("sneaky@fungry.test").orElseThrow();
        assertThat(saved.getRole()).isEqualTo(UserRole.CUSTOMER);
    }

    @Test
    @DisplayName("SEC-02: Login must rotate pre-existing JSESSIONID to prevent session fixation")
    void sec02_loginShouldRotateSessionIdToPreventSessionFixation() throws Exception {
        registerTestUser("fixation@fungry.test", "StrongPassword123");

        MockHttpSession preAuthSession = new MockHttpSession();
        String attackerKnownSessionId = preAuthSession.getId();

        MvcResult loginResult = mockMvc.perform(post("/api-v2.0/auth/login")
                        .session(preAuthSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userEmail": "fixation@fungry.test",
                                  "password": "StrongPassword123"
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn();

        MockHttpSession postAuthSession = (MockHttpSession) loginResult.getRequest().getSession(false);
        assertThat(postAuthSession).isNotNull();
        assertThat(postAuthSession.getId())
                .as("Post-login session ID must rotate away from pre-authentication session ID")
                .isNotEqualTo(attackerKnownSessionId);
    }

    @Test
    @DisplayName("SEC-05: CORS rejects untrusted origins and allows configured frontend origin with credentials")
    void sec05_corsEnforcesAllowedOrigins() throws Exception {
        mockMvc.perform(options("/api-v2.0/auth/login")
                        .header("Origin", "https://evil-attacker.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());

        mockMvc.perform(options("/api-v2.0/auth/login")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
    }

    @Test
    @DisplayName("CON-03: Second login for same user should expire first session (maximumSessions = 1)")
    void con03_secondLoginShouldExpireFirstSessionPerMaximumSessionsConfig() throws Exception {
        registerTestUser("single-session@fungry.test", "StrongPassword123");

        MockHttpSession browser1Session = loginAndGetSession("single-session@fungry.test", "StrongPassword123");
        MockHttpSession browser2Session = loginAndGetSession("single-session@fungry.test", "StrongPassword123");

        mockMvc.perform(get("/api-v2.0/users/fetch").session(browser2Session))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api-v2.0/users/fetch").session(browser1Session))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("CON-04: Soft-deleted / deactivated user (isActive=false) cannot log in")
    void con04_deactivatedUserCannotLogin() throws Exception {
        registerTestUser("deactivated@fungry.test", "StrongPassword123");
        MockHttpSession session = loginAndGetSession("deactivated@fungry.test", "StrongPassword123");

        mockMvc.perform(delete("/api-v2.0/users/delete").session(session))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api-v2.0/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userEmail": "deactivated@fungry.test",
                                  "password": "StrongPassword123"
                                }
                                """))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("CON-05: Deleting own account must immediately invalidate the active HttpSession")
    void con05_deletingAccountShouldInvalidateActiveSession() throws Exception {
        registerTestUser("selfdelete@fungry.test", "StrongPassword123");
        MockHttpSession session = loginAndGetSession("selfdelete@fungry.test", "StrongPassword123");

        mockMvc.perform(delete("/api-v2.0/users/delete").session(session))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api-v2.0/auth/me").session(session))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("CON-07: Admin changing a user's role expires their stale HttpSession immediately")
    void con07_adminRoleChangeImmediatelyExpiresUsersOldSession() throws Exception {
        User admin = new User();
        admin.setUserName("SuperAdmin");
        admin.setUserMail("superadmin@fungry.test");
        admin.setUserPasswordHash(passwordEncoder.encode("AdminPass123"));
        admin.setPhoneNumber("9000000000");
        admin.setRole(UserRole.ADMIN);
        admin.setIsActive(true);
        userRepository.save(admin);

        registerTestUser("promoted@fungry.test", "StrongPassword123");
        User target = userRepository.findByUserMail("promoted@fungry.test").orElseThrow();

        MockHttpSession userSession = loginAndGetSession("promoted@fungry.test", "StrongPassword123");
        MockHttpSession adminSession = loginAndGetSession("superadmin@fungry.test", "AdminPass123");

        mockMvc.perform(put("/api-v2.0/admin/users/" + target.getUserId())
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userName": "PromotedOwner",
                                  "userEmail": "promoted@fungry.test",
                                  "phoneNumber": "9876543210",
                                  "userRole": "RESTAURANT_OWNER"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userRole").value("RESTAURANT_OWNER"));

        // Old session with stale ROLE_CUSTOMER must now be expired (401)
        mockMvc.perform(get("/api-v2.0/auth/me").session(userSession))
                .andExpect(status().isUnauthorized());

        // Re-logging in issues a fresh session carrying the updated RESTAURANT_OWNER role
        MockHttpSession freshSession = loginAndGetSession("promoted@fungry.test", "StrongPassword123");
        mockMvc.perform(get("/api-v2.0/users/userRole").session(freshSession))
                .andExpect(status().isOk())
                .andExpect(content().string("\"RESTAURANT_OWNER\""));
    }

    @Test
    @DisplayName("CON-08: Changing password revokes active HttpSession immediately and requires new password")
    void con08_passwordChangeRevokesActiveSession() throws Exception {
        registerTestUser("passrotate@fungry.test", "OldPassword123");
        MockHttpSession session = loginAndGetSession("passrotate@fungry.test", "OldPassword123");

        mockMvc.perform(put("/api-v2.0/users/updatePassword")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "oldPassword": "OldPassword123",
                                  "newPassword": "NewPassword456"
                                }
                                """))
                .andExpect(status().isOk());

        // Previous session must be invalidated immediately
        mockMvc.perform(get("/api-v2.0/auth/me").session(session))
                .andExpect(status().isUnauthorized());

        // Old password rejected, new password succeeds
        mockMvc.perform(post("/api-v2.0/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userEmail": "passrotate@fungry.test",
                                  "password": "OldPassword123"
                                }
                                """))
                .andExpect(status().isUnauthorized());

        loginAndGetSession("passrotate@fungry.test", "NewPassword456");
    }

    @Test
    @DisplayName("CON-09: Profile/phone update reflects immediately on /auth/me and blocks self role escalation")
    void con09_profileUpdateRefreshesMeAndBlocksSelfRoleEscalation() throws Exception {
        registerTestUser("profile-sync@fungry.test", "StrongPassword123");
        MockHttpSession session = loginAndGetSession("profile-sync@fungry.test", "StrongPassword123");

        mockMvc.perform(put("/api-v2.0/users/updatePhone")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"number\": \"7777777777\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api-v2.0/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phoneNumber").value("7777777777"));

        // Self-update attempting to escalate to ADMIN must keep CUSTOMER
        mockMvc.perform(put("/api-v2.0/users/update")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userName": "UpdatedName",
                                  "userEmail": "profile-sync@fungry.test",
                                  "phoneNumber": "7777777777",
                                  "userRole": "ADMIN"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userName").value("UpdatedName"))
                .andExpect(jsonPath("$.userRole").value("CUSTOMER"));

        mockMvc.perform(get("/api-v2.0/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userName").value("UpdatedName"))
                .andExpect(jsonPath("$.userRole").value("CUSTOMER"));
    }

    private void registerTestUser(String email, String password) throws Exception {
        mockMvc.perform(post("/api-v2.0/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userName": "TestUser",
                                  "userEmail": "%s",
                                  "phoneNumber": "9876543210",
                                  "password": "%s"
                                }
                                """.formatted(email, password)))
                .andExpect(status().isCreated());
    }

    private MockHttpSession loginAndGetSession(String email, String password) throws Exception {
        MvcResult loginResult = mockMvc.perform(post("/api-v2.0/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userEmail": "%s",
                                  "password": "%s"
                                }
                                """.formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) loginResult.getRequest().getSession(false);
    }
}
