package com.carmatch.dto.cache;

import java.time.Instant;

/** The part of the totals that comes from what users do. */
public record ActivityTotals(Instant generatedAt, long users, long verifiedUsers,
                             long activeSessions, long completedSessions, long swipes) {
}
