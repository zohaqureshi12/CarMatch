package com.carmatch.dto.response.analytics;

import com.carmatch.enums.AnalyticsPeriod;

import java.time.Instant;
import java.util.List;

/** The users who registered in the period and how far they have come by now. */
public record FunnelResponse(Instant generatedAt, AnalyticsPeriod period, List<Step> steps) {

    public record Step(String name, long count, double percentOfFirst, double percentOfPrevious) {}
}
