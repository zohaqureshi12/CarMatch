package com.carmatch.api;

import com.carmatch.dto.response.SessionResponse;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class DateFormatTest extends ApiTest {

    @Test
    void datesAreSentInUtcWithTheOffset() throws Exception {
        SessionResponse session = new SessionResponse();
        session.setStartedAt(LocalDateTime.of(2026, 12, 19, 10, 0, 0, 123_456_789));
        String body = json.writeValueAsString(session);
        assertTrue(body.contains("\"startedAt\":\"2026-12-19T10:00:00Z\""), body);
        assertTrue(body.contains("\"completedAt\":null"), body);
    }
}
