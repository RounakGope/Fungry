package com.fung.fungry.auth;

import com.fung.fungry.Repository.OrderRepository;
import com.fung.fungry.Repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Input validation, boundary conditions, email normalization, and BCrypt abuse
 * protection tests for Registration & Login.
 *
 * Several tests here are expected to FAIL against the current codebase so you
 * can trace why validation annotations are bypassed or cause 500 errors.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthValidationAndAbuseTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OrderRepository orderRepository;

    @BeforeEach
    void cleanDatabase() {
        orderRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("VAL-01: Duplicate registration with exact same email returns 409 Conflict")
    void val01_duplicateEmailExactMatchReturns409Conflict() throws Exception {
        String payload = """
                {
                  "userName": "Alice",
                  "userEmail": "alice@fungry.test",
                  "phoneNumber": "9876543210",
                  "password": "StrongPassword123"
                }
                """;

        mockMvc.perform(post("/api-v2.0/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api-v2.0/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Email Already Present"));
    }

    @Test
    @DisplayName("VAL-02: Duplicate email differing only by case or leading/trailing spaces must return 409, and login should normalize email")
    void val02_emailCaseAndWhitespaceNormalizationOnSignupAndLogin() throws Exception {
        mockMvc.perform(post("/api-v2.0/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userName": "Alice",
                                  "userEmail": "alice@fungry.test",
                                  "phoneNumber": "9876543210",
                                  "password": "StrongPassword123"
                                }
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api-v2.0/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userName": "AliceClone",
                                  "userEmail": "  ALICE@Fungry.Test  ",
                                  "phoneNumber": "9876543210",
                                  "password": "StrongPassword123"
                                }
                                """))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api-v2.0/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userEmail": "  ALICE@Fungry.Test  ",
                                  "password": "StrongPassword123"
                                }
                                """))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("VAL-03: Blank or whitespace-only fields on signup must be rejected with 400 Bad Request")
    void val03_blankFieldsOnSignupShouldReturn400BadRequest() throws Exception {
        mockMvc.perform(post("/api-v2.0/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userName": "   ",
                                  "userEmail": "blankname@fungry.test",
                                  "phoneNumber": "",
                                  "password": "StrongPassword123"
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("VAL-04: Invalid email format on signup must return 400 Bad Request (not unhandled 500)")
    void val04_invalidEmailFormatShouldReturn400BadRequest() throws Exception {
        mockMvc.perform(post("/api-v2.0/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userName": "BadEmailUser",
                                  "userEmail": "not-a-valid-email",
                                  "phoneNumber": "9876543210",
                                  "password": "StrongPassword123"
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("VAL-05: Password shorter than 8 characters must be rejected with 400 Bad Request")
    void val05_shortPasswordUnder8CharactersShouldReturn400BadRequest() throws Exception {
        mockMvc.perform(post("/api-v2.0/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userName": "ShortPassUser",
                                  "userEmail": "shortpass@fungry.test",
                                  "phoneNumber": "9876543210",
                                  "password": "short77"
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("SEC-03: Oversized >72-byte password on signup/login must return 400 Bad Request (BCrypt limit & CPU DoS guard)")
    void sec03_oversizedPasswordOver72BytesShouldReturn400BadRequest() throws Exception {
        String hugePassword = "A".repeat(5000);

        mockMvc.perform(post("/api-v2.0/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userName": "HugePassUser",
                                  "userEmail": "hugepass@fungry.test",
                                  "phoneNumber": "9876543210",
                                  "password": "%s"
                                }
                                """.formatted(hugePassword)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("VAL-07 & VAL-08: Malformed JSON returns 400 and invalid credentials return 401 JSON")
    void val07_val08_malformedJsonReturns400AndWrongCredentialsReturn401() throws Exception {
        mockMvc.perform(post("/api-v2.0/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ malformed-json "))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api-v2.0/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userEmail": "nobody@fungry.test",
                                  "password": "WrongPassword123"
                                }
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));
    }
}
