package com.carmatch.controller;

import com.carmatch.dto.response.ApiResponse;
import com.carmatch.dto.response.analytics.*;
import com.carmatch.enums.AnalyticsPeriod;
import com.carmatch.service.AnalyticsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/analytics")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin - Analytics", description = "Usage numbers, up to 5 minutes old")
@PreAuthorize("hasRole('ADMIN')")
public class AnalyticsController {

    private static final String DEFAULT = "30d";

    private final AnalyticsService analytics;

    public AnalyticsController(AnalyticsService analytics) {
        this.analytics = analytics;
    }

    @GetMapping("/totals")
    @Operation(summary = "Users, cars, sessions and swipes since the beginning")
    public ApiResponse<TotalsResponse> totals() {
        return ok(analytics.totals());
    }

    @GetMapping("/growth")
    @Operation(summary = "New users and sessions per day (period: 7d or 30d)")
    public ApiResponse<GrowthResponse> growth(@RequestParam(defaultValue = DEFAULT) String period) {
        return ok(analytics.growth(AnalyticsPeriod.parse(period)));
    }

    @GetMapping("/engagement")
    @Operation(summary = "Completion rate, like rate and swipes per session (period: 7d, 30d or all)")
    public ApiResponse<EngagementResponse> engagement(@RequestParam(defaultValue = DEFAULT) String period) {
        return ok(analytics.engagement(AnalyticsPeriod.parse(period)));
    }

    @GetMapping("/cars")
    @Operation(summary = "Top 10 liked, passed and suggested cars (period: 7d, 30d or all)")
    public ApiResponse<PopularityResponse> cars(@RequestParam(defaultValue = DEFAULT) String period) {
        return ok(analytics.popularity(AnalyticsPeriod.parse(period)));
    }

    @GetMapping("/preferences")
    @Operation(summary = "How the questionnaire was answered (period: 7d, 30d or all)")
    public ApiResponse<PreferencesResponse> preferences(@RequestParam(defaultValue = DEFAULT) String period) {
        return ok(analytics.preferences(AnalyticsPeriod.parse(period)));
    }

    @GetMapping("/funnel")
    @Operation(summary = "From registration to a completed session (period: 7d, 30d or all)")
    public ApiResponse<FunnelResponse> funnel(@RequestParam(defaultValue = DEFAULT) String period) {
        return ok(analytics.funnel(AnalyticsPeriod.parse(period)));
    }

    private static <T> ApiResponse<T> ok(T data) {
        return ApiResponse.success("Analytics retrieved successfully", data);
    }
}
