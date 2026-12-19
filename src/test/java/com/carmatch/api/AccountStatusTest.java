package com.carmatch.api;

import com.carmatch.entity.User;
import com.carmatch.enums.Role;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

import java.util.Map;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AccountStatusTest extends ApiTest {

    @Test
    void deactivatedUser_losesAccessAndCannotRefresh() throws Exception {
        User user = newUser(Role.USER);
        JsonNode tokens = login(user);
        String token = tokens.path("token").asText();
        String admin = login(newUser(Role.ADMIN)).path("token").asText();
        get("/api/users/me", token).andExpect(status().isOk());

        call(HttpMethod.PATCH, "/api/admin/users/" + user.getId() + "/deactivate", admin, null)
                .andExpect(status().isOk());

        get("/api/users/me", token).andExpect(status().isUnauthorized());
        refresh(tokens.path("refreshToken").asText()).andExpect(status().isUnauthorized());

        // The refresh tokens are gone, not just blocked
        call(HttpMethod.PATCH, "/api/admin/users/" + user.getId() + "/activate", admin, null)
                .andExpect(status().isOk());
        refresh(tokens.path("refreshToken").asText()).andExpect(status().isUnauthorized());
        tryLogin(user.getEmail(), PASSWORD).andExpect(status().isOk());
    }

    @Test
    void deactivatingAnAdmin_returns403AndChangesNothing() throws Exception {
        User other = newUser(Role.ADMIN);
        String admin = login(newUser(Role.ADMIN)).path("token").asText();

        call(HttpMethod.PATCH, "/api/admin/users/" + other.getId() + "/deactivate", admin, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value("error"))
                .andExpect(jsonPath("$.message").value("Cannot deactivate an admin account"));

        tryLogin(other.getEmail(), PASSWORD).andExpect(status().isOk());
    }

    @Test
    void deletedUser_isRejected() throws Exception {
        User user = newUser(Role.USER);
        JsonNode tokens = login(user);
        user.setIsDeleted(true);
        users.save(user);

        get("/api/users/me", tokens.path("token").asText()).andExpect(status().isUnauthorized());
        refresh(tokens.path("refreshToken").asText()).andExpect(status().isUnauthorized());
        tryLogin(user.getEmail(), PASSWORD).andExpect(status().isUnauthorized());
    }

    @Test
    void unverifiedUser_isRejected() throws Exception {
        User user = newUser(Role.USER);
        JsonNode tokens = login(user);
        user.setIsEmailVerified(false);
        users.save(user);

        get("/api/users/me", tokens.path("token").asText()).andExpect(status().isUnauthorized());
        refresh(tokens.path("refreshToken").asText()).andExpect(status().isUnauthorized());
    }

    @Test
    void passwordChange_revokesRefreshTokens() throws Exception {
        JsonNode tokens = login(newUser(Role.USER));

        call(HttpMethod.PATCH, "/api/users/me/change-password", tokens.path("token").asText(), Map.of(
                "currentPassword", PASSWORD, "newPassword", "password456", "confirmPassword", "password456"))
                .andExpect(status().isOk());

        refresh(tokens.path("refreshToken").asText()).andExpect(status().isUnauthorized());
        get("/api/users/me", tokens.path("token").asText()).andExpect(status().isOk());
    }

    @Test
    void wrongPassword_doesNotRevealAccountStatus() throws Exception {
        User user = newUser(Role.USER);
        user.setIsActive(false);
        users.save(user);

        tryLogin(user.getEmail(), "wrong-password").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
        tryLogin(user.getEmail(), PASSWORD).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Your account has been deactivated"));
    }
}
