package com.carmatch.service;

import com.carmatch.config.CacheConfig;
import com.carmatch.dto.cache.ActivityTotals;
import com.carmatch.dto.cache.CarCounts;
import com.carmatch.enums.CarStatus;
import com.carmatch.repository.AnalyticsRepository;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The two halves of the totals, cached apart: car counts are evicted when an admin changes a car,
 * the rest just expires. A class of its own so that the calls go through the cache proxy.
 */
@Component
public class AnalyticsTotals {

    private final AnalyticsRepository repository;
    private final Clock clock;

    public AnalyticsTotals(AnalyticsRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Cacheable(cacheNames = CacheConfig.ANALYTICS_CATALOG, key = "'cars'")
    public CarCounts cars() {
        Map<String, Long> found = repository.carsByStatus();
        Map<String, Long> all = new LinkedHashMap<>();
        for (CarStatus status : CarStatus.values()) {
            all.put(status.name(), found.getOrDefault(status.name(), 0L));
        }
        all.put("DELETED", found.getOrDefault("DELETED", 0L));
        return new CarCounts(now(), all);
    }

    @Cacheable(cacheNames = CacheConfig.ANALYTICS_TOTALS, key = "'activity'")
    public ActivityTotals activity() {
        var users = repository.users();
        var sessions = repository.sessions(null);
        return new ActivityTotals(now(), users.users(), users.verified(),
                sessions.sessions() - sessions.completed(), sessions.completed(), sessions.swipes());
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.SECONDS);
    }
}
