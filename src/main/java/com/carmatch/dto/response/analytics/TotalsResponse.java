package com.carmatch.dto.response.analytics;

import java.time.Instant;
import java.util.Map;

/** carsByStatus has every CarStatus, plus DELETED for deleted cars whatever their status was. */
public record TotalsResponse(Instant generatedAt, long users, long verifiedUsers,
                             Map<String, Long> carsByStatus, Sessions sessions, long swipes) {

    public record Sessions(long active, long completed) {}
}
