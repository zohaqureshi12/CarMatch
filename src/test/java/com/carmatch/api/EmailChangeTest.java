package com.carmatch.api;

import com.carmatch.entity.User;
import com.carmatch.enums.Role;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;

import java.util.Date;
import java.util.Map;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class EmailChangeTest extends ApiTest {

    @Value("${jwt.secret}") private String secret;

    @Test
    void userStaysLoggedIn() throws Exception {
        String token = login(newUser(Role.USER)).path("token").asText();
        String changed = newEmail();

        call(HttpMethod.PUT, "/api/users/me", token, Map.of("name", "New", "email", changed.toUpperCase()))
                .andExpect(status().isOk());

        get("/api/users/me", token).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value(changed));
    }

    /** A changes email, B then registers the old address: A's old token must not open B's account. */
    @Test
    void oldTokenNeverOpensAnotherAccount() throws Exception {
        User a = newUser(Role.USER);
        String tokenOfA = login(a).path("token").asText();
        String oldEmail = a.getEmail();
        a.setEmail(newEmail());
        users.save(a);
        User b = newUser(Role.USER);
        b.setEmail(oldEmail);
        users.save(b);

        get("/api/users/me", tokenOfA).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(a.getId()));
    }

    @Test
    void tokenWithAnEmailInside_isRejected() throws Exception {
        User user = newUser(Role.USER);
        String old = Jwts.builder().subject(user.getEmail())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret))).compact();
        get("/api/users/me", old).andExpect(status().isUnauthorized());
    }
}
