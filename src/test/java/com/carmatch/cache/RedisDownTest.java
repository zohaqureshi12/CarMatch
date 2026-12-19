package com.carmatch.cache;

import com.carmatch.enums.AnalyticsPeriod;
import com.carmatch.service.AnalyticsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.cache.CacheManager;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Nothing listens on port 1. The app has to start and work anyway. */
@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = {
        "spring.cache.type=redis",
        "spring.data.redis.url=redis://default:not-a-real-password@localhost:1",
        "spring.datasource.url=jdbc:h2:mem:redis-down;MODE=PostgreSQL;NON_KEYWORDS=YEAR"})
class RedisDownTest extends CacheTestBase {

    @Autowired private CacheManager caches;
    @Autowired private MockMvc mvc;
    @Autowired private AnalyticsService analytics;

    @Test
    void everythingWorksFromTheDatabase(CapturedOutput output) throws Exception {
        assertInstanceOf(RedisCacheManager.class, caches);

        assertEquals("Nexon", search().getContent().get(0).getModel());
        assertEquals("Nexon", service.getCarById(id).getModel());
        service.updateCar(id, renamedTo("Punch"));
        assertEquals("Punch", search().getContent().get(0).getModel());
        assertEquals("Punch", service.getCarById(id).getModel());
        service.deleteCar(id);
        assertEquals(0, search().getTotalElements());
        assertEquals(5, analytics.totals().users());
        assertEquals(30, analytics.growth(AnalyticsPeriod.LAST_30_DAYS).days().size());
        assertEquals(4, analytics.funnel(AnalyticsPeriod.ALL).steps().size());
        mvc.perform(get("/api/health")).andExpect(status().isOk());

        String log = output.getAll();
        assertEquals(1, log.split("using the database instead", -1).length - 1, "one warning a minute");
        assertFalse(log.contains("not-a-real-password"));
    }
}
