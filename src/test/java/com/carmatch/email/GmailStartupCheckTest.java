package com.carmatch.email;

import com.carmatch.config.EmailConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.annotation.EnableAsync;

import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OutputCaptureExtension.class)
class GmailStartupCheckTest {

    private static final CountDownLatch release = new CountDownLatch(1);

    @Configuration
    @EnableAsync
    @Import({EmailConfig.class, GmailStartupCheck.class})
    static class SlowGoogle {
        @Bean
        @Primary
        GmailAccessTokenProvider slowTokens() {
            GmailAccessTokenProvider tokens = Mockito.mock(GmailAccessTokenProvider.class);
            when(tokens.getAccessToken()).thenAnswer(call -> {
                release.await();
                return "token";
            });
            return tokens;
        }
    }

    /** A real start with a non-test profile and dummy values. The token provider is a mock. */
    @Test
    @Timeout(30)
    void startupFinishesWhileGoogleIsStillSilent(CapturedOutput output) {
        SpringApplication app = new SpringApplication(SlowGoogle.class);
        app.setWebApplicationType(WebApplicationType.NONE);
        ConfigurableApplicationContext context = app.run(
                "--spring.profiles.active=wiring", "--app.required-env=",
                "--gmail.client-id=x", "--gmail.client-secret=x", "--gmail.refresh-token=x",
                "--gmail.sender-address=carmatch@example.com");
        try {
            assertTrue(context.isRunning());
            assertInstanceOf(GmailEmailSender.class, context.getBean(EmailSender.class));
            assertFalse(output.getAll().contains("GMAIL_TOKEN_OK"));
        } finally {
            release.countDown();
            context.close(); // waits for the email threads
        }
        assertTrue(output.getAll().contains("GMAIL_TOKEN_OK"));
    }

    @Test
    void aDeadTokenIsLoggedWithItsCodeAndNotThrown(CapturedOutput output) {
        GmailAccessTokenProvider tokens = mock(GmailAccessTokenProvider.class);
        when(tokens.getAccessToken()).thenThrow(new EmailSendException(
                EmailSendException.REFRESH_TOKEN_INVALID, "regenerate it", false));

        assertDoesNotThrow(() -> new GmailStartupCheck(tokens).check());

        assertTrue(output.getAll().contains("GMAIL_REFRESH_TOKEN_INVALID: regenerate it"));
    }
}
