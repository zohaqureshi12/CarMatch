package com.carmatch.api;

import com.carmatch.email.FakeEmailSender;
import com.carmatch.entity.User;
import com.carmatch.enums.Role;
import com.carmatch.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Base for tests that call the real endpoints. Not transactional on purpose: a transaction around
 * the test would hide a missing one in the app. Every test uses its own emails and IP address.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
abstract class ApiTest {

    static final String PASSWORD = "password123";
    private static final AtomicInteger number = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder passwords;
    @Autowired FakeEmailSender sender;
    @Autowired ObjectMapper json;

    private String ip;

    @BeforeEach
    void newClient() {
        sender.reset();
        ip = "10.1.0." + number.incrementAndGet();
    }

    static String newEmail() {
        return "user" + number.incrementAndGet() + "@example.com";
    }

    ResultActions call(HttpMethod method, String path, String token, Object body) throws Exception {
        MockHttpServletRequestBuilder request = request(method, path)
                .with(r -> { r.setRemoteAddr(ip); return r; });
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    ResultActions get(String path, String token) throws Exception {
        return call(HttpMethod.GET, path, token, null);
    }

    ResultActions post(String path, String token, Object body) throws Exception {
        return call(HttpMethod.POST, path, token, body);
    }

    JsonNode data(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString()).path("data");
    }

    /** A verified, active account. */
    User newUser(Role role) {
        User user = new User();
        user.setName("Someone");
        user.setEmail(newEmail());
        user.setPassword(passwords.encode(PASSWORD));
        user.setRole(role);
        user.setIsActive(true);
        user.setIsEmailVerified(true);
        return users.save(user);
    }

    ResultActions tryLogin(String email, String password) throws Exception {
        return post("/api/auth/login", null, Map.of("email", email, "password", password));
    }

    /** The data of a successful login: token, refreshToken, userId, ... */
    JsonNode login(User user) throws Exception {
        return data(tryLogin(user.getEmail(), PASSWORD));
    }

    ResultActions refresh(String refreshToken) throws Exception {
        return post("/api/auth/refresh", null, Map.of("refreshToken", refreshToken));
    }
}
