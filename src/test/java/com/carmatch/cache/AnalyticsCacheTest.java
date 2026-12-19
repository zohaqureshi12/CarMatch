package com.carmatch.cache;

import com.carmatch.enums.AnalyticsPeriod;
import com.carmatch.enums.CarStatus;
import com.carmatch.service.AnalyticsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.TestPropertySource;

import java.util.Map;

import static com.carmatch.enums.AnalyticsPeriod.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Which analytics are cached and what evicts them. Uses an in-memory cache and no real queries. */
@TestPropertySource(properties = {
        "spring.cache.type=simple",
        "spring.datasource.url=jdbc:h2:mem:analytics-cache;MODE=PostgreSQL;NON_KEYWORDS=YEAR"})
class AnalyticsCacheTest extends CacheTestBase {

    @Autowired private AnalyticsService analytics;
    @Autowired private CacheManager caches;

    @BeforeEach
    void emptyCaches() {
        caches.getCacheNames().forEach(name -> caches.getCache(name).clear());
    }

    private void callEverything(AnalyticsPeriod period) {
        analytics.totals();
        analytics.growth(period);
        analytics.engagement(period);
        analytics.popularity(period);
        analytics.preferences(period);
        analytics.funnel(period);
    }

    @Test
    void secondCall_runsNoQueries() {
        callEverything(LAST_30_DAYS);
        clearInvocations(analyticsRepository);
        callEverything(LAST_30_DAYS);
        verifyNoInteractions(analyticsRepository);
    }

    @Test
    void eachPeriod_isCachedSeparately() {
        analytics.funnel(LAST_7_DAYS);
        analytics.funnel(LAST_30_DAYS);
        analytics.funnel(ALL);
        analytics.funnel(LAST_7_DAYS);
        verify(analyticsRepository, times(3)).funnel(any());
        assertEquals(java.util.Set.of("7d", "30d", "all"),
                ((Map<?, ?>) caches.getCache("analytics-funnel").getNativeCache()).keySet());
    }

    @ParameterizedTest
    @ValueSource(strings = {"create", "update", "approve", "reject", "delete"})
    void carChange_updatesTheCarCountsAtOnce_andNothingElse(String action) {
        callEverything(LAST_30_DAYS);
        clearInvocations(analyticsRepository);
        when(analyticsRepository.carsByStatus()).thenReturn(Map.of("PENDING", 9L));

        switch (action) {
            case "create" -> service.createCar(newCar());
            case "update" -> service.updateCar(id, renamedTo("Punch"));
            case "approve" -> service.approveCar(id);
            case "reject" -> service.rejectCar(id);
            case "delete" -> service.deleteCar(id);
        }

        assertEquals(9, analytics.totals().carsByStatus().get(CarStatus.PENDING.name()));
        callEverything(LAST_30_DAYS);
        verify(analyticsRepository, times(1)).carsByStatus();
        verifyNoMoreInteractions(analyticsRepository);
    }
}
