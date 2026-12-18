package com.carmatch.api;

import com.carmatch.entity.User;
import com.carmatch.enums.Role;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Date;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SecurityErrorsTest extends ApiTest {

    @Value("${jwt.secret}") private String secret;

    private static void expectJson(ResultActions result, int status) throws Exception {
        result.andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$.status").value("error"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void missingToken_returns401Json() throws Exception {
        expectJson(get("/api/users/me", null), 401);
    }

    @Test
    void invalidToken_returns401Json() throws Exception {
        expectJson(get("/api/users/me", "not.a.token"), 401);
    }

    @Test
    void expiredToken_returns401Json() throws Exception {
        User user = newUser(Role.USER);
        String expired = Jwts.builder().subject(String.valueOf(user.getId()))
                .expiration(new Date(System.currentTimeMillis() - 1000))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret))).compact();
        expectJson(get("/api/users/me", expired), 401);
    }

    @Test
    void userOnAdminRoute_returns403Json() throws Exception {
        expectJson(get("/api/admin/users", login(newUser(Role.USER)).path("token").asText()), 403);
    }
}
