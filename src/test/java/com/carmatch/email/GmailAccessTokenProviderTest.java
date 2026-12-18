package com.carmatch.email;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

/** Google is mocked. Any request that was not expected makes the test fail. */
class GmailAccessTokenProviderTest {

    private Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private MockRestServiceServer google;
    private GmailAccessTokenProvider tokens;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        google = MockRestServiceServer.bindTo(builder).build();
        Clock clock = new Clock() {
            @Override public ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(ZoneId zone) { return this; }
            @Override public Instant instant() { return now; }
        };
        tokens = new GmailAccessTokenProvider(builder.build(), clock, "test-id", "test-secret", "test-refresh");
    }

    private void expectToken(String token) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>(Map.of(
                "grant_type", List.of("refresh_token"), "client_id", List.of("test-id"),
                "client_secret", List.of("test-secret"), "refresh_token", List.of("test-refresh")));
        google.expect(ExpectedCount.once(), requestTo(GmailAccessTokenProvider.TOKEN_URL))
                .andExpect(content().formData(form))
                .andRespond(withSuccess("{\"access_token\":\"" + token + "\",\"expires_in\":3600}",
                        MediaType.APPLICATION_JSON));
    }

    private EmailSendException failWith(HttpStatus status, String body) {
        google.expect(requestTo(GmailAccessTokenProvider.TOKEN_URL))
                .andRespond(withStatus(status).contentType(MediaType.APPLICATION_JSON).body(body));
        EmailSendException e = assertThrows(EmailSendException.class, tokens::getAccessToken);
        assertFalse(e.getMessage().contains("test-refresh") || e.getMessage().contains("test-secret"));
        return e;
    }

    @Test
    void tokenIsReusedUntilFiveMinutesBeforeExpiry() {
        expectToken("first");
        expectToken("second");

        assertEquals("first", tokens.getAccessToken());
        now = now.plus(Duration.ofMinutes(55)).minusSeconds(1);
        assertEquals("first", tokens.getAccessToken());
        now = now.plusSeconds(1);
        assertEquals("second", tokens.getAccessToken());
        google.verify();
    }

    @Test
    void invalidateForcesANewTokenButIgnoresAnOldOne() {
        expectToken("first");
        expectToken("second");

        tokens.getAccessToken();
        tokens.invalidate("first");
        assertEquals("second", tokens.getAccessToken());
        tokens.invalidate("first"); // late answer from another thread
        assertEquals("second", tokens.getAccessToken());
        google.verify();
    }

    @Test
    void simultaneousCallersShareOneExchange() throws Exception {
        expectToken("shared");
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return tokens.getAccessToken();
                }));
            }
            start.countDown();
            for (Future<String> result : results) {
                assertEquals("shared", result.get(5, TimeUnit.SECONDS));
            }
        } finally {
            pool.shutdownNow();
        }
        google.verify();
    }

    @Test
    void invalidGrantSaysToRegenerateTheToken() {
        EmailSendException e = failWith(HttpStatus.BAD_REQUEST, "{\"error\":\"invalid_grant\"}");
        assertEquals("GMAIL_REFRESH_TOKEN_INVALID", e.getCode());
        assertTrue(e.getMessage().contains("GMAIL_REFRESH_TOKEN"));
        assertFalse(e.isRetryable());
    }

    @Test
    void invalidClientHasItsOwnCode() {
        EmailSendException e = failWith(HttpStatus.UNAUTHORIZED, "{\"error\":\"invalid_client\"}");
        assertEquals("GMAIL_CLIENT_INVALID", e.getCode());
        assertFalse(e.isRetryable());
    }

    @Test
    void serverErrorIsRetryableEvenWhenItIsNotJson() {
        EmailSendException e = failWith(HttpStatus.BAD_GATEWAY, "<html>oops</html>");
        assertEquals("GMAIL_UNAVAILABLE", e.getCode());
        assertTrue(e.isRetryable());
    }

    @Test
    void answerWithoutATokenIsAnError() {
        EmailSendException e = failWith(HttpStatus.OK, "{}");
        assertEquals("GMAIL_TOKEN_FAILED", e.getCode());
    }
}
