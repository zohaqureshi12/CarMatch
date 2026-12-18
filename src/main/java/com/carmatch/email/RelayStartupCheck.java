package com.carmatch.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Asks the relay for its health in the background after startup, so a broken relay shows up in
 * the deploy log and not with the first user. Sends no email. Never delays or stops startup.
 */
@Component
@Profile("!test")
public class RelayStartupCheck {

    static final int LOW_QUOTA = 20;

    private static final Logger log = LoggerFactory.getLogger(RelayStartupCheck.class);

    private final EmailRelayClient relay;

    public RelayStartupCheck(EmailRelayClient relay) {
        this.relay = relay;
    }

    @Async("emailExecutor")
    @EventListener(ApplicationReadyEvent.class)
    public void check() {
        try {
            int left = relay.call(Map.of("action", "health"), "HEALTHY").path("remainingQuota").asInt();
            log.info("RELAY_OK ({} emails left today)", left);
            if (left < LOW_QUOTA) {
                log.warn("RELAY_QUOTA_LOW: only {} emails left today", left);
            }
        } catch (EmailSendException e) {
            log.error("{}: {}", e.getCode(), e.getMessage());
        } catch (RuntimeException e) {
            log.error("{}: unexpected {}", EmailSendException.UNAVAILABLE, e.getClass().getSimpleName());
        }
    }
}
