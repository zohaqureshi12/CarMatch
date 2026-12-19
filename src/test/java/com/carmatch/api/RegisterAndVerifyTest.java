package com.carmatch.api;

import com.carmatch.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class RegisterAndVerifyTest extends ApiTest {

    private String email;

    @BeforeEach
    void chooseEmail() {
        email = newEmail();
    }

    private ResultActions register() throws Exception {
        return post("/api/auth/register", null, Map.of("name", "Someone", "email", email, "password", PASSWORD));
    }

    private ResultActions verify(String otp) throws Exception {
        return post("/api/auth/verify-otp", null, Map.of("email", email, "otp", otp));
    }

    private String nextCode() throws Exception {
        return sender.attempts.poll(5, TimeUnit.SECONDS).code();
    }

    private static String wrong(String code) {
        return code.equals("123456") ? "654321" : "123456";
    }

    @Test
    void register_returnsNoTokens() throws Exception {
        register().andExpect(status().isOk()).andExpect(jsonPath("$.status").value("success"))
                .andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.nullValue()));
        tryLogin(email, PASSWORD).andExpect(status().isUnauthorized());
    }

    @Test
    void verify_returnsWorkingTokens() throws Exception {
        register();
        JsonNode data = data(verify(nextCode()).andExpect(status().isOk()));

        assertEquals("USER", data.path("role").asText());
        assertEquals("Someone", data.path("name").asText());
        get("/api/users/me", data.path("token").asText()).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(data.path("userId").asLong()));
        refresh(data.path("refreshToken").asText()).andExpect(status().isOk());
    }

    /** Otherwise knowing an email address would be enough to log in. */
    @Test
    void verifyAgain_neverReturnsTokens() throws Exception {
        register();
        String code = nextCode();
        verify(code).andExpect(status().isOk());
        for (String otp : new String[]{code, wrong(code)}) {
            verify(otp).andExpect(status().isConflict()).andExpect(jsonPath("$.data").isEmpty());
        }
    }

    @Test
    void resendForAVerifiedEmail_returns409AndSendsNothing() throws Exception {
        register();
        verify(nextCode()).andExpect(status().isOk());

        post("/api/auth/resend-otp", null, Map.of("email", email)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value("error"))
                .andExpect(jsonPath("$.message").value("Email is already verified. Please log in."));
        assertNull(sender.attempts.poll(300, TimeUnit.MILLISECONDS));
    }

    @Test
    void resendForAnUnknownEmail_stillReturns404() throws Exception {
        post("/api/auth/resend-otp", null, Map.of("email", email)).andExpect(status().isNotFound());
    }

    @Test
    void responsesHaveNoDevOtpField() throws Exception {
        register();
        JsonNode data = data(verify(nextCode()).andExpect(status().isOk()));
        assertFalse(data.has("devOtp"));
    }

    @Test
    void fiveWrongCodes_invalidateTheCodeUntilResend() throws Exception {
        register();
        String code = nextCode();
        for (int i = 0; i < 5; i++) {
            verify(wrong(code)).andExpect(status().isUnauthorized());
        }
        verify(code).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message", containsString("request a new one")));

        post("/api/auth/resend-otp", null, Map.of("email", email)).andExpect(status().isOk());
        verify(nextCode()).andExpect(status().isOk());
    }

    @Test
    void fourWrongCodes_stillAllowTheRightOne() throws Exception {
        register();
        String code = nextCode();
        for (int i = 0; i < 4; i++) {
            verify(wrong(code)).andExpect(status().isUnauthorized());
        }
        verify(code).andExpect(status().isOk());
    }

    @Test
    void registeringAgain_returns409AndTheLoginPageFlowStillWorks() throws Exception {
        register();
        nextCode();
        register().andExpect(status().isConflict());

        // Login page: "Need to verify your email?" sends a new code, then verifies it
        post("/api/auth/resend-otp", null, Map.of("email", email)).andExpect(status().isOk());
        JsonNode data = data(verify(nextCode()).andExpect(status().isOk()));
        get("/api/users/me", data.path("token").asText()).andExpect(status().isOk());
    }

    @Test
    void deactivatedUser_cannotGetTokensByVerifying() throws Exception {
        register();
        String code = nextCode();
        User user = users.findByEmail(email).orElseThrow();
        user.setIsActive(false);
        users.save(user);
        verify(code).andExpect(status().isUnauthorized());
    }
}
