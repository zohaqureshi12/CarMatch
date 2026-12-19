package com.carmatch.dto.response.analytics;

import com.carmatch.enums.AnalyticsPeriod;

import java.time.Instant;
import java.util.List;

/** At most 10 cars per list. Equal counts are ordered by car id. */
public record PopularityResponse(Instant generatedAt, AnalyticsPeriod period,
                                 List<CarStats> mostLiked, List<CarStats> mostPassed, List<CarStats> mostSuggested) {

    /** available: false when the car is deleted or no longer approved, so users cannot open it. */
    public record CarStats(long carId, String brand, String model, boolean available,
                           long likes, long passes, double likeRate, long suggestions) {}
}
