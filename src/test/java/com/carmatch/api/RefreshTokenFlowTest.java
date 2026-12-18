package com.carmatch.api;

import com.carmatch.enums.Role;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class RefreshTokenFlowTest extends ApiTest {

    @Test
    void logout_revokesToken() throws Exception {
        String refreshToken = login(newUser(Role.USER)).path("refreshToken").asText();
        Map<String, String> body = Map.of("refreshToken", refreshToken);

        post("/api/auth/logout", null, body).andExpect(status().isOk());
        refresh(refreshToken).andExpect(status().isUnauthorized());
        post("/api/auth/logout", null, body).andExpect(status().isOk()); // again: still fine
    }

    @Test
    void rotatedToken_cannotBeReused() throws Exception {
        String first = login(newUser(Role.USER)).path("refreshToken").asText();

        String second = data(refresh(first).andExpect(status().isOk())).path("refreshToken").asText();

        assertNotEquals(first, second);
        refresh(first).andExpect(status().isUnauthorized());
        refresh(second).andExpect(status().isOk());
    }
}
