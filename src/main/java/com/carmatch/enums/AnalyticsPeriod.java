package com.carmatch.enums;

import com.carmatch.exception.BadRequestException;
import com.fasterxml.jackson.annotation.JsonValue;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;

/** A fixed set, so there are only a few cache keys per metric. */
public enum AnalyticsPeriod {

    LAST_7_DAYS("7d", 7),
    LAST_30_DAYS("30d", 30),
    ALL("all", 0);

    /** Days start at midnight in India, where the users are. The database stores UTC. */
    public static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final String value;
    private final int days;

    AnalyticsPeriod(String value, int days) {
        this.value = value;
        this.days = days;
    }

    public static AnalyticsPeriod parse(String text) {
        return Arrays.stream(values())
                .filter(period -> period.value.equals(text))
                .findFirst()
                .orElseThrow(() -> new BadRequestException("period must be one of 7d, 30d, all"));
    }

    @JsonValue
    public String getValue() {
        return value;
    }

    /** The first day of the period. Today counts as a full day. Null for all. */
    public LocalDate firstDay(Clock clock) {
        return this == ALL ? null : LocalDate.now(clock.withZone(ZONE)).minusDays(days - 1);
    }

    /** The start of the first day as stored in the database (UTC). Null for all. */
    public LocalDateTime startUtc(Clock clock) {
        return this == ALL ? null : firstDay(clock).atStartOfDay(ZONE)
                .withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }
}
