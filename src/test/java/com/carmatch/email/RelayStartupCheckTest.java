package com.carmatch.email;

import com.carmatch.config.EmailConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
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

import java.util.Map;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OutputCaptureExtension.class)
class RelayStartupCheckTest {

    private static final Map<String, String> HEALTH = Map.of("action", "health");
    private static final CountDownLatch release = new CountDownLatch(1);

    private static JsonNode quota(int left) {
        return JsonNodeFactory.instance.objectNode().put("remainingQuota", left);
    }

    @Configuration
    @EnableAsync
    @Import({EmailConfig.class, RelayStartupCheck.class})
    static class SilentRelay {
        @Bean
        @Primary
        EmailRelayClient silentRelay() {
            EmailRelayClient relay = mock(EmailRelayClient.class);
            when(relay.call(HEALTH, "HEALTHY")).thenAnswer(call -> {
                release.await();
                return quota(97);
            });
            return relay;
        }
    }

    /** A real start with a non-test profile and dummy values. The relay is a mock. */
    @Test
    @Timeout(30)
    void startupFinishesWhileTheRelayIsSilent(CapturedOutput output) {
        SpringApplication app = new SpringApplication(SilentRelay.class);
        app.setWebApplicationType(WebApplicationType.NONE);
        ConfigurableApplicationContext context = app.run(
                "--spring.profiles.active=wiring", "--app.required-env=",
                "--email.relay.url=https://script.google.com/macros/s/test-id/exec",
                "--email.relay.secret=" + "x".repeat(32));
        try {
            assertTrue(context.isRunning());
            assertInstanceOf(RelayEmailSender.class, context.getBean(EmailSender.class));
            assertFalse(output.getAll().contains("RELAY_OK"));
        } finally {
            release.countDown();
            context.close(); // waits for the email threads
        }
        assertTrue(output.getAll().contains("RELAY_OK (97 emails left today)"));
        assertFalse(output.getAll().contains("RELAY_QUOTA_LOW"));
    }

    private static void checkWithQuota(int left) {
        EmailRelayClient relay = mock(EmailRelayClient.class);
        when(relay.call(HEALTH, "HEALTHY")).thenReturn(quota(left));
        new RelayStartupCheck(relay).check();
    }

    @Test
    void warnsBelowTwenty(CapturedOutput output) {
        checkWithQuota(20);
        assertFalse(output.getAll().contains("RELAY_QUOTA_LOW"));
        checkWithQuota(19);
        assertTrue(output.getAll().contains("RELAY_OK (19 emails left today)"));
        assertTrue(output.getAll().contains("RELAY_QUOTA_LOW"));
    }

    @Test
    void aBrokenRelayIsLoggedWithItsCodeAndNotThrown(CapturedOutput output) {
        EmailRelayClient relay = mock(EmailRelayClient.class);
        when(relay.call(HEALTH, "HEALTHY")).thenThrow(
                new EmailSendException(EmailSendException.AUTH_FAILED, "wrong secret", false));
        assertDoesNotThrow(() -> new RelayStartupCheck(relay).check());
        assertTrue(output.getAll().contains("RELAY_AUTH_FAILED: wrong secret"));
    }
}
