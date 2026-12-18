package com.carmatch.email;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RelayEmailSenderTest {

    private static final Map<String, String> REQUEST = Map.of("to", "user@example.com", "code", "123456");
    private static final EmailSendException OUTAGE =
            new EmailSendException(EmailSendException.UNAVAILABLE, "timeout", true);

    private final EmailRelayClient relay = mock(EmailRelayClient.class);
    private final List<Duration> pauses = new ArrayList<>();
    private final RelayEmailSender sender = new RelayEmailSender(relay, pauses::add);

    private void send() {
        sender.sendCode("user@example.com", "123456");
    }

    @Test
    void outageThenSuccess() {
        when(relay.call(REQUEST, "SENT")).thenThrow(OUTAGE).thenReturn(JsonNodeFactory.instance.objectNode());
        send();
        verify(relay, times(2)).call(REQUEST, "SENT");
        assertEquals(List.of(Duration.ofSeconds(1)), pauses);
    }

    @Test
    void givesUpAfterThreeAttempts() {
        when(relay.call(REQUEST, "SENT")).thenThrow(OUTAGE);
        assertSame(OUTAGE, assertThrows(EmailSendException.class, this::send));
        verify(relay, times(3)).call(REQUEST, "SENT");
        assertEquals(List.of(Duration.ofSeconds(1), Duration.ofSeconds(3)), pauses);
    }

    @Test
    void permanentErrorsAreNotRetried() {
        when(relay.call(REQUEST, "SENT")).thenThrow(
                new EmailSendException(EmailSendException.QUOTA_EXCEEDED, "none left", false));
        assertThrows(EmailSendException.class, this::send);
        verify(relay, times(1)).call(REQUEST, "SENT");
        assertTrue(pauses.isEmpty());
    }
}
