package com.carmatch.email;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** Sends through the Gmail API over HTTPS, because Render's free tier blocks SMTP. */
public class GmailEmailSender implements EmailSender {

    static final String SEND_URL = "https://gmail.googleapis.com/gmail/v1/users/me/messages/send";

    private static final Logger log = LoggerFactory.getLogger(GmailEmailSender.class);
    // One pause between each pair of attempts, so 3 attempts in total.
    private static final List<Duration> PAUSES = List.of(Duration.ofSeconds(1), Duration.ofSeconds(3));
    private static final Set<String> RATE_LIMITS = Set.of("rateLimitExceeded", "userRateLimitExceeded");

    private final RestClient http;
    private final GmailAccessTokenProvider tokens;
    private final String senderAddress;
    private final Consumer<Duration> pause;

    public GmailEmailSender(RestClient http, GmailAccessTokenProvider tokens, String senderAddress) {
        this(http, tokens, senderAddress, GmailEmailSender::sleep);
    }

    GmailEmailSender(RestClient http, GmailAccessTokenProvider tokens, String senderAddress,
                     Consumer<Duration> pause) {
        if (!MimeMessageBuilder.isPlainAddress(senderAddress)) {
            throw new IllegalStateException("GMAIL_SENDER_ADDRESS must be a plain email address.");
        }
        this.http = http;
        this.tokens = tokens;
        this.senderAddress = senderAddress;
        this.pause = pause;
    }

    @Override
    public void send(String to, String subject, String text, String html) {
        String raw = MimeMessageBuilder.buildRaw(senderAddress, to, subject, text, html);
        for (int attempt = 0; ; attempt++) {
            try {
                sendOnce(raw);
                return;
            } catch (EmailSendException e) {
                if (!e.isRetryable() || attempt == PAUSES.size()) {
                    throw e;
                }
                log.warn("Email attempt {} failed, retrying: {}", attempt + 1, e.getMessage());
                pause.accept(PAUSES.get(attempt));
            }
        }
    }

    private void sendOnce(String raw) {
        String token = tokens.getAccessToken();
        try {
            post(raw, token);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() != 401) {
                throw explain(e);
            }
            // Gmail no longer accepts this access token: get a new one and try once more.
            tokens.invalidate(token);
            try {
                post(raw, tokens.getAccessToken());
            } catch (RestClientResponseException again) {
                throw explain(again);
            }
        }
    }

    private void post(String raw, String token) {
        try {
            http.post().uri(SEND_URL)
                    .headers(headers -> headers.setBearerAuth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("raw", raw))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException e) {
            throw e;
        } catch (RestClientException e) {
            // After a timeout the email may already be on its way. A second copy of the same code is harmless.
            throw new EmailSendException(EmailSendException.GMAIL_UNAVAILABLE,
                    "Could not reach the Gmail API (timeout or network error).", true);
        }
    }

    private static EmailSendException explain(RestClientResponseException e) {
        int status = e.getStatusCode().value();
        JsonNode error = GmailAccessTokenProvider.parse(e.getResponseBodyAsString()).path("error");
        String reason = error.path("errors").path(0).path("reason").asText("unknown");
        boolean retryable = status >= 500 || status == 429
                || (status == 403 && RATE_LIMITS.contains(reason));
        return new EmailSendException(
                retryable ? EmailSendException.GMAIL_UNAVAILABLE : EmailSendException.SEND_FAILED,
                "The Gmail API answered " + status + " (" + reason + ").", retryable);
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EmailSendException(EmailSendException.GMAIL_UNAVAILABLE,
                    "Stopped before the next attempt because the app is shutting down.", false);
        }
    }
}
