package com.carmatch.email;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Exchanges the long-lived refresh token for a short-lived access token and caches it.
 * The methods are synchronized, so simultaneous emails cause only one exchange.
 */
public class GmailAccessTokenProvider {

    static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final Duration RENEW_BEFORE_EXPIRY = Duration.ofMinutes(5);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final RestClient http;
    private final Clock clock;
    private final String clientId;
    private final String clientSecret;
    private final String refreshToken;

    private String accessToken;
    private Instant renewAt = Instant.MIN;

    public GmailAccessTokenProvider(RestClient http, Clock clock,
                                    String clientId, String clientSecret, String refreshToken) {
        this.http = http;
        this.clock = clock;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.refreshToken = refreshToken;
    }

    public synchronized String getAccessToken() {
        if (accessToken == null || !clock.instant().isBefore(renewAt)) {
            exchange();
        }
        return accessToken;
    }

    /** Forgets this token after Gmail rejected it, unless another thread already replaced it. */
    public synchronized void invalidate(String rejectedToken) {
        if (rejectedToken.equals(accessToken)) {
            accessToken = null;
        }
    }

    private void exchange() {
        accessToken = null;

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "refresh_token");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("refresh_token", refreshToken);

        JsonNode body;
        try {
            body = http.post().uri(TOKEN_URL)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException e) {
            throw explain(e);
        } catch (RestClientException e) {
            throw new EmailSendException(EmailSendException.GMAIL_UNAVAILABLE,
                    "Could not reach Google's token service (timeout or network error).", true);
        }

        String token = body == null ? "" : body.path("access_token").asText("");
        if (token.isEmpty()) {
            throw new EmailSendException(EmailSendException.TOKEN_FAILED,
                    "Google's token response had no access token.", false);
        }
        renewAt = clock.instant()
                .plusSeconds(body.path("expires_in").asLong(0))
                .minus(RENEW_BEFORE_EXPIRY);
        accessToken = token;
    }

    private static EmailSendException explain(RestClientResponseException e) {
        int status = e.getStatusCode().value();
        if (status >= 500 || status == 429) {
            return new EmailSendException(EmailSendException.GMAIL_UNAVAILABLE,
                    "Google's token service answered " + status + ".", true);
        }
        String error = parse(e.getResponseBodyAsString()).path("error").asText("unknown");
        return switch (error) {
            case "invalid_grant" -> new EmailSendException(EmailSendException.REFRESH_TOKEN_INVALID,
                    "the refresh token is expired or revoked. Regenerate it with tools/gmail-token "
                            + "and update GMAIL_REFRESH_TOKEN.", false);
            case "invalid_client" -> new EmailSendException(EmailSendException.CLIENT_INVALID,
                    "Google does not accept GMAIL_CLIENT_ID / GMAIL_CLIENT_SECRET.", false);
            default -> new EmailSendException(EmailSendException.TOKEN_FAILED,
                    "Google's token service answered " + status + " (" + error + ").", false);
        };
    }

    static JsonNode parse(String json) {
        try {
            return JSON.readTree(json);
        } catch (Exception e) {
            return JSON.createObjectNode(); // an error page instead of JSON
        }
    }
}
