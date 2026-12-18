package com.carmatch.security;

import com.carmatch.entity.User;
import com.carmatch.enums.Role;
import com.carmatch.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.*;

/** Uses the real web server, because MockMvc skips URL decoding and upload limits. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class RateLimitingFilterTest {

    @LocalServerPort private int port;
    @Autowired private UserRepository users;
    @Autowired private PasswordEncoder passwords;

    private final HttpClient http = HttpClient.newHttpClient();

    private HttpRequest.Builder to(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
    }

    private int post(String path) throws Exception {
        return http.send(to(path).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{}")).build(),
                HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    @Test
    void encodedPath_isStillLimited() throws Exception {
        for (int i = 0; i < 20; i++) {
            assertEquals(400, post("/api/auth/refresh")); // empty body, but it uses up the limit
        }
        assertEquals(429, post("/api/auth/refresh"));
        assertEquals(429, post("/api/auth/r%65fresh"));
    }

    @Test
    void tenRegistrationsPerHour() throws Exception {
        for (int i = 0; i < 10; i++) {
            assertEquals(400, post("/api/auth/register"));
        }
        assertEquals(429, post("/api/auth/register"));
    }

    @Test
    void tooLargeImage_returns413() throws Exception {
        User admin = new User();
        admin.setName("Admin"); admin.setEmail("upload-admin@example.com");
        admin.setPassword(passwords.encode("password123"));
        admin.setRole(Role.ADMIN); admin.setIsActive(true); admin.setIsEmailVerified(true);
        users.save(admin);
        String login = http.send(to("/api/auth/login").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"email\":\"upload-admin@example.com\",\"password\":\"password123\"}")).build(),
                HttpResponse.BodyHandlers.ofString()).body();
        String token = login.replaceAll("(?s).*\"token\":\"([^\"]+)\".*", "$1");

        byte[] head = ("--b\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.jpg\"\r\n"
                + "Content-Type: image/jpeg\r\n\r\n").getBytes();
        byte[] tail = "\r\n--b--\r\n".getBytes();
        byte[] body = new byte[head.length + 12_000_000 + tail.length];
        System.arraycopy(head, 0, body, 0, head.length);
        System.arraycopy(tail, 0, body, body.length - tail.length, tail.length);

        HttpResponse<String> response = http.send(to("/api/admin/cars/upload-image")
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "multipart/form-data; boundary=b")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(413, response.statusCode());
        assertTrue(response.body().contains("5MB"), response.body());
    }
}
