package com.carmatch.dto.cache;

import java.time.Instant;
import java.util.Map;

/** The part of the totals that changes when an admin changes a car. */
public record CarCounts(Instant generatedAt, Map<String, Long> byStatus) {
}
