package com.carmatch.dto.response.analytics;

import com.carmatch.enums.AnalyticsPeriod;

import java.time.Instant;

/** Rates are percentages from 0 to 100. */
public record EngagementResponse(Instant generatedAt, AnalyticsPeriod period,
                                 long sessions, long completedSessions, double completionRate,
                                 long swipes, long likes, long passes, double likeRate,
                                 double avgSwipesPerSession) {}
