package com.carmatch.cache;

import com.carmatch.enums.AnalyticsPeriod;
import com.carmatch.service.AnalyticsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verifyNoInteractions;

/** The real thing: Valkey 8 like Render, reached with a username and password. Skipped without Docker. */
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "spring.cache.type=redis",
        "app.cache.pause-after-failure=1s",
        "spring.datasource.url=jdbc:h2:mem:redis-real;MODE=PostgreSQL;NON_KEYWORDS=YEAR"})
class RedisCacheTest extends CacheTestBase {

    private static final String FIRST_PAGE =
            "carmatch:v1:car-search::fuel=-|type=-|gear=-|sort=price,asc|p=0|s=9";

    @Container
    static GenericContainer<?> valkey = new GenericContainer<>("valkey/valkey:8-alpine")
            .withCommand("valkey-server", "--requirepass", "test-only")
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void url(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.url", () -> "redis://default:test-only@"
                + valkey.getHost() + ":" + valkey.getMappedPort(6379));
    }

    @Autowired private StringRedisTemplate redis;
    @Autowired private AnalyticsService analytics;

    @BeforeEach
    void emptyRedis() {
        redis.delete(redis.keys("*"));
    }

    @Test
    void hitsComeFromRedis_withTheRightKeysAndTtl() {
        search();
        service.getCarById(id);
        var page = search();
        var car = service.getCarById(id);

        verifySearches(1);
        verifyLookups(1);
        assertEquals("Nexon", page.getContent().get(0).getModel());
        assertEquals(1, page.getTotalElements());
        assertNotNull(car.getCreatedAt());

        String detail = "carmatch:v1:car-detail::" + id;
        assertEquals(Set.of(FIRST_PAGE, detail), redis.keys("*"));
        for (String key : Set.of(FIRST_PAGE, detail)) {
            long seconds = redis.getExpire(key);
            assertTrue(seconds > 290 && seconds <= 300, key + " expires in " + seconds);
        }
    }

    @Test
    void update_evictsEverySearchAndOnlyThatCar() {
        search();
        search(null, null, null, 1, 9, "desc");
        service.getCarById(id);
        redis.opsForValue().set("carmatch:v1:car-detail::999999", "{}");
        redis.opsForValue().set("someone-else", "stays");

        service.updateCar(id, renamedTo("Punch"));

        assertEquals(Set.of("carmatch:v1:car-detail::999999", "someone-else"), redis.keys("*"));
        assertEquals("Punch", search().getContent().get(0).getModel());
    }

    @Test
    void analytics_comeBackFromRedisUnchanged() {
        var totals = analytics.totals();
        var growth = analytics.growth(AnalyticsPeriod.LAST_7_DAYS);
        clearInvocations(analyticsRepository);

        assertEquals(totals, analytics.totals());
        assertEquals(growth, analytics.growth(AnalyticsPeriod.LAST_7_DAYS));
        verifyNoInteractions(analyticsRepository);
        assertEquals(Set.of("carmatch:v1:analytics-catalog::cars", "carmatch:v1:analytics-totals::activity",
                "carmatch:v1:analytics-growth::7d"), redis.keys("*"));
        assertTrue(redis.getExpire("carmatch:v1:analytics-growth::7d") > 290);

        service.approveCar(id);
        assertFalse(redis.hasKey("carmatch:v1:analytics-catalog::cars"));
        assertTrue(redis.hasKey("carmatch:v1:analytics-totals::activity"));
    }

    @Test
    void unreadableEntry_isReplaced() {
        redis.opsForValue().set(FIRST_PAGE, "not json");
        assertEquals(1, search().getTotalElements());
        clearInvocations(cars);
        assertEquals(1, search().getTotalElements());
        verifySearches(0);
    }

    @Test
    void frozenRedis_isSkippedAndThenUsedAgain() throws Exception {
        search(); // connected
        var docker = DockerClientFactory.instance().client();
        docker.pauseContainerCmd(valkey.getContainerId()).exec();
        try {
            // Two commands of 250 ms at most, then nothing at all
            assertTimeout(Duration.ofSeconds(3), () -> assertEquals(1, search().getTotalElements()));
            assertTimeout(Duration.ofMillis(200), () -> assertEquals(1, search().getTotalElements()));
        } finally {
            docker.unpauseContainerCmd(valkey.getContainerId()).exec();
        }
        Thread.sleep(1500); // longer than the pause set above
        search();
        clearInvocations(cars);
        search();
        verifySearches(0);
    }
}
