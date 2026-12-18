package com.carmatch.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Sends through the Apps Script relay over HTTPS, because Render's free tier blocks SMTP. */
public class RelayEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(RelayEmailSender.class);
    // One pause between each pair of attempts, so 3 attempts in total.
    private static final List<Duration> PAUSES = List.of(Duration.ofSeconds(1), Duration.ofSeconds(3));

    private final EmailRelayClient relay;
    private final Consumer<Duration> pause;

    public RelayEmailSender(EmailRelayClient relay) {
        this(relay, RelayEmailSender::sleep);
    }

    RelayEmailSender(EmailRelayClient relay, Consumer<Duration> pause) {
        this.relay = relay;
        this.pause = pause;
    }

    @Override
    public void sendCode(String to, String code) {
        for (int attempt = 0; ; attempt++) {
            try {
                relay.call(Map.of("to", to, "code", code), "SENT");
                return;
            } catch (EmailSendException e) {
                // After a timeout the email may already be sent. A second copy of the same code is harmless.
                if (!e.isRetryable() || attempt == PAUSES.size()) {
                    throw e;
                }
                log.warn("Email attempt {} failed, retrying: {}", attempt + 1, e.getMessage());
                pause.accept(PAUSES.get(attempt));
            }
        }
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EmailSendException(EmailSendException.UNAVAILABLE,
                    "Stopped before the next attempt because the app is shutting down.", false);
        }
    }
}
