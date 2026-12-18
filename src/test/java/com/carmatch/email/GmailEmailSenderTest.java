package com.carmatch.email;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;

import java.net.SocketTimeoutException;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.hamcrest.Matchers.matchesPattern;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

/** Google is mocked. Any request that was not expected makes the test fail. */
class GmailEmailSenderTest {

    private final List<Duration> pauses = new ArrayList<>();
    private MockRestServiceServer google;
    private GmailEmailSender sender;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        google = MockRestServiceServer.bindTo(builder).build();
        RestClient http = builder.build();
        sender = new GmailEmailSender(http,
                new GmailAccessTokenProvider(http, Clock.systemUTC(), "id", "secret", "refresh"),
                "carmatch@example.com", pauses::add);
    }

    @AfterEach
    void everyExpectedRequestWasMade() {
        google.verify();
    }

    private void token(String token) {
        google.expect(requestTo(GmailAccessTokenProvider.TOKEN_URL)).andRespond(withSuccess(
                "{\"access_token\":\"" + token + "\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));
    }

    private void gmail(String token, ResponseCreator answer) {
        google.expect(requestTo(GmailEmailSender.SEND_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.raw", matchesPattern("[A-Za-z0-9_-]+")))
                .andRespond(answer);
    }

    private static ResponseCreator forbidden(String reason) {
        return withStatus(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":{\"code\":403,\"errors\":[{\"reason\":\"" + reason + "\"}]}}");
    }

    private void send() {
        sender.send("user@example.com", "Verify", "123456", "<p>123456</p>");
    }

    private EmailSendException sendFails() {
        return assertThrows(EmailSendException.class, this::send);
    }

    @Test
    void sendsTwoEmailsWithOneToken() {
        token("t1");
        gmail("t1", withSuccess());
        gmail("t1", withSuccess());
        send();
        send();
        assertTrue(pauses.isEmpty());
    }

    @Test
    void serverErrorThenSuccess() {
        token("t1");
        gmail("t1", withServerError());
        gmail("t1", withSuccess());
        send();
        assertEquals(List.of(Duration.ofSeconds(1)), pauses);
    }

    @Test
    void givesUpAfterThreeServerErrors() {
        token("t1");
        gmail("t1", withServerError());
        gmail("t1", withServerError());
        gmail("t1", withServerError());
        assertEquals("GMAIL_UNAVAILABLE", sendFails().getCode());
        assertEquals(List.of(Duration.ofSeconds(1), Duration.ofSeconds(3)), pauses);
    }

    @Test
    void timeoutAndTooManyRequestsAreRetried() {
        token("t1");
        gmail("t1", withException(new SocketTimeoutException("timeout")));
        gmail("t1", withStatus(HttpStatus.TOO_MANY_REQUESTS));
        gmail("t1", withSuccess());
        send();
        assertEquals(2, pauses.size());
    }

    @Test
    void tokenServiceOutageIsRetriedToo() {
        google.expect(requestTo(GmailAccessTokenProvider.TOKEN_URL)).andRespond(withServerError());
        token("t1");
        gmail("t1", withSuccess());
        send();
        assertEquals(1, pauses.size());
    }

    @Test
    void rejectedAccessTokenIsReplacedOnce() {
        token("old");
        gmail("old", withStatus(HttpStatus.UNAUTHORIZED));
        token("new");
        gmail("new", withSuccess());
        send();
    }

    @Test
    void secondRejectionStops() {
        token("old");
        gmail("old", withStatus(HttpStatus.UNAUTHORIZED));
        token("new");
        gmail("new", withStatus(HttpStatus.UNAUTHORIZED));
        assertEquals("GMAIL_SEND_FAILED", sendFails().getCode());
    }

    @Test
    void invalidGrantIsNotRetried() {
        google.expect(requestTo(GmailAccessTokenProvider.TOKEN_URL)).andRespond(
                withBadRequest().contentType(MediaType.APPLICATION_JSON).body("{\"error\":\"invalid_grant\"}"));
        assertEquals("GMAIL_REFRESH_TOKEN_INVALID", sendFails().getCode());
        assertTrue(pauses.isEmpty());
    }

    @Test
    void rateLimitIsRetriedButMissingPermissionIsNot() {
        token("t1");
        gmail("t1", forbidden("userRateLimitExceeded"));
        gmail("t1", forbidden("insufficientPermissions"));
        EmailSendException e = sendFails();
        assertEquals("GMAIL_SEND_FAILED", e.getCode());
        assertTrue(e.getMessage().contains("insufficientPermissions"));
        assertEquals(1, pauses.size());
    }

    @Test
    void badSenderAddressStopsStartup() {
        assertThrows(IllegalStateException.class, () -> new GmailEmailSender(null, null, "not an address"));
    }
}
