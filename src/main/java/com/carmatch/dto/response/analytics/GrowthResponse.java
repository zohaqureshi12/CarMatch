package com.carmatch.dto.response.analytics;

import com.carmatch.enums.AnalyticsPeriod;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** One entry per day, oldest first, including days on which nothing happened. */
public record GrowthResponse(Instant generatedAt, AnalyticsPeriod period, String timezone, List<Day> days) {

    public record Day(LocalDate date, long newUsers, long newSessions) {}
}
