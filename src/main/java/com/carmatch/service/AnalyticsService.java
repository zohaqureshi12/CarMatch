package com.carmatch.service;

import com.carmatch.config.CacheConfig;
import com.carmatch.dto.response.analytics.*;
import com.carmatch.enums.AnalyticsPeriod;
import com.carmatch.exception.BadRequestException;
import com.carmatch.repository.AnalyticsRepository;
import com.carmatch.util.Rates;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Admin analytics. docs/analytics.md defines what each number counts. Not transactional on purpose:
 * a slow Redis must not hold on to one of the few database connections.
 */
@Service
public class AnalyticsService {

    private final AnalyticsRepository repository;
    private final AnalyticsTotals totals;
    private final SessionService sessions;
    private final Clock clock;

    public AnalyticsService(AnalyticsRepository repository, AnalyticsTotals totals,
                            SessionService sessions, Clock clock) {
        this.repository = repository;
        this.totals = totals;
        this.sessions = sessions;
        this.clock = clock;
    }

    /** Not cached itself, its two halves are. */
    public TotalsResponse totals() {
        var cars = totals.cars();
        var activity = totals.activity();
        // The older of the two, so it never claims to be fresher than it is
        Instant generatedAt = cars.generatedAt().isBefore(activity.generatedAt())
                ? cars.generatedAt() : activity.generatedAt();
        return new TotalsResponse(generatedAt, activity.users(), activity.verifiedUsers(), cars.byStatus(),
                new TotalsResponse.Sessions(activity.activeSessions(), activity.completedSessions()),
                activity.swipes());
    }

    @Cacheable(cacheNames = CacheConfig.ANALYTICS_GROWTH, key = "#period.value")
    public GrowthResponse growth(AnalyticsPeriod period) {
        if (period == AnalyticsPeriod.ALL) { // one entry per day, so it needs a limit
            throw new BadRequestException("period must be one of 7d, 30d");
        }
        String zone = AnalyticsPeriod.ZONE.getId();
        LocalDateTime since = period.startUtc(clock);
        Map<LocalDate, Long> users = repository.newUsersPerDay(since, zone);
        Map<LocalDate, Long> started = repository.newSessionsPerDay(since, zone);

        // SQL only returns days on which something happened. The chart needs the others too.
        LocalDate today = LocalDate.now(clock.withZone(AnalyticsPeriod.ZONE));
        List<GrowthResponse.Day> days = period.firstDay(clock).datesUntil(today.plusDays(1))
                .map(day -> new GrowthResponse.Day(day,
                        users.getOrDefault(day, 0L), started.getOrDefault(day, 0L)))
                .toList();
        return new GrowthResponse(now(), period, zone, days);
    }

    @Cacheable(cacheNames = CacheConfig.ANALYTICS_ENGAGEMENT, key = "#period.value")
    public EngagementResponse engagement(AnalyticsPeriod period) {
        var counts = repository.sessions(period.startUtc(clock));
        return new EngagementResponse(now(), period,
                counts.sessions(), counts.completed(), Rates.percent(counts.completed(), counts.sessions()),
                counts.swipes(), counts.likes(), counts.swipes() - counts.likes(),
                Rates.percent(counts.likes(), counts.swipes()),
                Rates.average(counts.swipes(), counts.sessions()));
    }

    @Cacheable(cacheNames = CacheConfig.ANALYTICS_CARS, key = "#period.value")
    public PopularityResponse popularity(AnalyticsPeriod period) {
        LocalDateTime since = period.startUtc(clock);
        return new PopularityResponse(now(), period, repository.mostLiked(since),
                repository.mostPassed(since), repository.mostSuggested(since));
    }

    @Cacheable(cacheNames = CacheConfig.ANALYTICS_PREFERENCES, key = "#period.value")
    public PreferencesResponse preferences(AnalyticsPeriod period) {
        Map<String, Map<String, Long>> counts = repository.answers(period.startUtc(clock));
        List<PreferencesResponse.Question> questions = new ArrayList<>();
        for (Map<String, Object> question : sessions.getQuestions()) {
            String key = (String) question.get("questionKey");
            Map<String, Long> found = counts.getOrDefault(key, Map.of());
            List<String> options = ((List<?>) question.get("options")).stream().map(String::valueOf).toList();
            long answered = options.stream().mapToLong(option -> found.getOrDefault(option, 0L)).sum();
            questions.add(new PreferencesResponse.Question(key, (String) question.get("questionText"), answered,
                    options.stream().map(option -> {
                        long count = found.getOrDefault(option, 0L);
                        return new PreferencesResponse.Answer(option, count, Rates.percent(count, answered));
                    }).toList()));
        }
        return new PreferencesResponse(now(), period, questions);
    }

    @Cacheable(cacheNames = CacheConfig.ANALYTICS_FUNNEL, key = "#period.value")
    public FunnelResponse funnel(AnalyticsPeriod period) {
        var counts = repository.funnel(period.startUtc(clock));
        long first = counts.registered();
        return new FunnelResponse(now(), period, List.of(
                step("registered", first, first, first),
                step("verified", counts.verified(), first, first),
                step("startedSession", counts.started(), first, counts.verified()),
                step("completedSession", counts.completed(), first, counts.started())));
    }

    private static FunnelResponse.Step step(String name, long count, long first, long previous) {
        return new FunnelResponse.Step(name, count, Rates.percent(count, first), Rates.percent(count, previous));
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.SECONDS);
    }
}
