package com.carmatch.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Gets one access token in the background after startup, so a dead refresh token shows up
 * in the deploy log and not with the first user. Never delays or stops startup.
 */
@Component
@Profile("!test")
public class GmailStartupCheck {

    private static final Logger log = LoggerFactory.getLogger(GmailStartupCheck.class);

    private final GmailAccessTokenProvider tokens;

    public GmailStartupCheck(GmailAccessTokenProvider tokens) {
        this.tokens = tokens;
    }

    @Async("emailExecutor")
    @EventListener(ApplicationReadyEvent.class)
    public void check() {
        try {
            tokens.getAccessToken();
            log.info("GMAIL_TOKEN_OK");
        } catch (EmailSendException e) {
            log.error("{}: {}", e.getCode(), e.getMessage());
        } catch (RuntimeException e) {
            log.error("{}: unexpected {}", EmailSendException.TOKEN_FAILED, e.getClass().getSimpleName());
        }
    }
}
