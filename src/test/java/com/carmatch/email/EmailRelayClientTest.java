package com.carmatch.email;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;

import java.net.SocketTimeoutException;
import java.net.URI;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

/** Google is mocked. Any request that was not expected makes the test fail. */
class EmailRelayClientTest {

    private static final URI RELAY = URI.create("https://script.google.com/macros/s/test-id/exec");
    // Encoded characters must arrive at Google exactly as it sent them.
    private static final URI RESULT = URI.create(
            "https://script.googleusercontent.com/macros/echo?user_content_key=a%2Fb%3D&lib=x");
    private static final String SECRET = "test-secret-that-is-long-enough-00000";

    private MockRestServiceServer google;
    private EmailRelayClient relay;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        google = MockRestServiceServer.bindTo(builder).build();
        relay = new EmailRelayClient(builder.build(), RELAY, SECRET);
    }

    @AfterEach
    void everyExpectedRequestWasMade() {
        google.verify();
    }

    private void post(ResponseCreator answer) {
        google.expect(requestTo(RELAY)).andExpect(method(HttpMethod.POST)).andRespond(answer);
    }

    private void postThenResult(ResponseCreator result) {
        post(withStatus(HttpStatus.FOUND).location(RESULT));
        google.expect(requestTo(RESULT)).andExpect(method(HttpMethod.GET)).andRespond(result);
    }

    private static ResponseCreator json(String body) {
        return withSuccess(body, MediaType.APPLICATION_JSON);
    }

    private EmailSendException callFails() {
        EmailSendException e = assertThrows(EmailSendException.class, () -> relay.call(
                Map.of("to", "user@example.com", "code", "123456"), "SENT"));
        assertFalse(e.getMessage().contains(SECRET), "secret in the message");
        assertFalse(e.getMessage().contains("test-id"), "relay URL in the message");
        return e;
    }

    @Test
    void sendsExactlySecretToAndCodeAndReadsTheRedirectedAnswer() {
        google.expect(requestTo(RELAY))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json("{\"secret\":\"" + SECRET
                        + "\",\"to\":\"user@example.com\",\"code\":\"123456\"}", true)) // strict: nothing else
                .andRespond(withStatus(HttpStatus.FOUND).location(RESULT));
        google.expect(requestTo(RESULT))
                .andExpect(method(HttpMethod.GET))
                .andExpect(content().string("")) // the secret does not travel to the second server
                .andRespond(json("{\"ok\":true,\"code\":\"SENT\",\"message\":\"Email accepted.\"}"));

        relay.call(Map.of("to", "user@example.com", "code", "123456"), "SENT");
    }

    @Test
    void healthSendsExactlySecretAndAction() {
        google.expect(requestTo(RELAY))
                .andExpect(content().json("{\"secret\":\"" + SECRET + "\",\"action\":\"health\"}", true))
                .andRespond(json("{\"ok\":true,\"code\":\"HEALTHY\",\"message\":\"m\",\"remainingQuota\":97}"));

        assertEquals(97, relay.call(Map.of("action", "health"), "HEALTHY").path("remainingQuota").asInt());
    }

    @ParameterizedTest
    @CsvSource({
            "AUTH_FAILED,       RELAY_AUTH_FAILED,    false",
            "QUOTA_EXCEEDED,    RELAY_QUOTA_EXCEEDED, false",
            "NOT_CONFIGURED,    RELAY_NOT_CONFIGURED, false",
            "INVALID_RECIPIENT, RELAY_REJECTED,       false",
            "INVALID_CODE,      RELAY_REJECTED,       false",
            "BAD_REQUEST,       RELAY_REJECTED,       false",
            "TOO_LARGE,         RELAY_REJECTED,       false",
            "INTERNAL,          RELAY_UNAVAILABLE,    true",
            "SOMETHING_NEW,     RELAY_BAD_DEPLOYMENT, false"})
    void everyRelayCodeHasALogCode(String relayCode, String logCode, boolean retryable) {
        postThenResult(json("{\"ok\":false,\"code\":\"" + relayCode + "\",\"message\":\"m\"}"));
        EmailSendException e = callFails();
        assertEquals(logCode, e.getCode());
        assertEquals(retryable, e.isRetryable());
    }

    @Test
    void okWithAnotherCodeIsNotSuccess() {
        postThenResult(json("{\"ok\":true,\"code\":\"ALIVE\",\"message\":\"m\"}"));
        assertEquals("RELAY_BAD_DEPLOYMENT", callFails().getCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://accounts.google.com/ServiceLogin", "http://script.googleusercontent.com/macros/echo",
            "https://script.googleusercontent.com.evil.example/x", "/relative"})
    void redirectsToAnywhereElseAreNotFollowed(String location) {
        post(withStatus(HttpStatus.FOUND).location(URI.create(location)));
        EmailSendException e = callFails();
        assertEquals("RELAY_BAD_DEPLOYMENT", e.getCode());
        assertFalse(e.isRetryable());
    }

    @Test
    void redirectWithoutAnAddressAndDoubleRedirectAreErrors() {
        post(withStatus(HttpStatus.FOUND));
        assertEquals("RELAY_BAD_DEPLOYMENT", callFails().getCode());
        google.reset();
        postThenResult(withStatus(HttpStatus.FOUND).location(RESULT));
        assertEquals("RELAY_BAD_DEPLOYMENT", callFails().getCode());
    }

    @ParameterizedTest
    @CsvSource({"401, false", "403, false", "404, false", "429, true", "500, true", "503, true"})
    void httpErrors(int status, boolean retryable) {
        post(withStatus(HttpStatus.valueOf(status)));
        EmailSendException e = callFails();
        assertEquals(retryable ? "RELAY_UNAVAILABLE" : "RELAY_BAD_DEPLOYMENT", e.getCode());
        assertEquals(retryable, e.isRetryable());
    }

    @Test
    void timeoutOnEitherRequestIsRetryable() {
        post(withException(new SocketTimeoutException("timeout")));
        assertTrue(callFails().isRetryable());
        google.reset();
        postThenResult(withException(new SocketTimeoutException("timeout")));
        assertTrue(callFails().isRetryable());
    }

    @ParameterizedTest
    @ValueSource(strings = {"<html>Sorry, unable to open the file</html>", "", "[]", "null"})
    void anAnswerThatIsNotAJsonObjectIsRetryable(String body) {
        postThenResult(withSuccess(body, MediaType.TEXT_HTML));
        EmailSendException e = callFails();
        assertEquals("RELAY_UNAVAILABLE", e.getCode());
        assertTrue(e.isRetryable());
    }
}
