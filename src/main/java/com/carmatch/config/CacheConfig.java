package com.carmatch.config;

import com.carmatch.dto.cache.ActivityTotals;
import com.carmatch.dto.cache.CarCounts;
import com.carmatch.dto.cache.CarSearchPage;
import com.carmatch.dto.response.CarResponse;
import com.carmatch.dto.response.analytics.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.SocketOptions;
import io.lettuce.core.TimeoutOptions;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.cache.RedisCacheManagerBuilderCustomizer;
import org.springframework.boot.autoconfigure.data.redis.LettuceClientConfigurationBuilderCustomizer;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.interceptor.CacheResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.BatchStrategies;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/** What is cached, for how long and in which format. CacheFailures handles a broken Redis. */
@Configuration
@EnableCaching
public class CacheConfig implements CachingConfigurer {

    public static final String CAR_SEARCH = "car-search";
    public static final String CAR_DETAIL = "car-detail";
    public static final String ANALYTICS_CATALOG = "analytics-catalog";
    public static final String ANALYTICS_TOTALS = "analytics-totals";
    public static final String ANALYTICS_GROWTH = "analytics-growth";
    public static final String ANALYTICS_ENGAGEMENT = "analytics-engagement";
    public static final String ANALYTICS_CARS = "analytics-cars";
    public static final String ANALYTICS_PREFERENCES = "analytics-preferences";
    public static final String ANALYTICS_FUNNEL = "analytics-funnel";

    /** Every cache and the one type it holds. */
    static final Map<String, Class<?>> TYPES = Map.of(
            CAR_SEARCH, CarSearchPage.class,
            CAR_DETAIL, CarResponse.class,
            ANALYTICS_CATALOG, CarCounts.class,
            ANALYTICS_TOTALS, ActivityTotals.class,
            ANALYTICS_GROWTH, GrowthResponse.class,
            ANALYTICS_ENGAGEMENT, EngagementResponse.class,
            ANALYTICS_CARS, PopularityResponse.class,
            ANALYTICS_PREFERENCES, PreferencesResponse.class,
            ANALYTICS_FUNNEL, FunnelResponse.class);

    // Raise the version when a cached class changes shape, so old entries are not read
    static final String PREFIX = "carmatch:v1:";

    // Admin changes to cars evict right away, so there it only matters when an eviction fails.
    // Analytics of user activity are never evicted: they are up to this old.
    static final Duration TTL = Duration.ofMinutes(5);

    private final ObjectProvider<CacheFailures> failures;

    public CacheConfig(ObjectProvider<CacheFailures> failures) {
        this.failures = failures;
    }

    @Override
    public CacheErrorHandler errorHandler() {
        return failures.getObject();
    }

    @Override
    public CacheResolver cacheResolver() {
        return failures.getObject();
    }

    /** Adjusts Boot's cache manager instead of replacing it, so spring.cache.type keeps working. */
    @Bean
    RedisCacheManagerBuilderCustomizer typedCaches(RedisConnectionFactory redis) {
        Map<String, RedisCacheConfiguration> caches = new HashMap<>();
        TYPES.forEach((name, type) -> caches.put(name, json(type)));
        return builder -> builder
                // SCAN in small steps. The default, KEYS, blocks Redis while it runs.
                .cacheWriter(RedisCacheWriter.nonLockingRedisCacheWriter(redis, BatchStrategies.scan(100)))
                .withInitialCacheConfigurations(caches)
                .disableCreateOnMissingCache();
    }

    private static RedisCacheConfiguration json(Class<?> type) {
        return RedisCacheConfiguration.defaultCacheConfig()
                .prefixCacheNameWith(PREFIX)
                .entryTtl(TTL)
                .disableCachingNullValues()
                .serializeValuesWith(SerializationPair.fromSerializer(serializer(type)));
    }

    /** Each cache knows its one type, so no class names are stored in Redis or trusted from it. */
    static <T> Jackson2JsonRedisSerializer<T> serializer(Class<T> type) {
        // Its own mapper: the API's one cuts off fractions of a second. Not a bean on purpose,
        // Boot would then no longer create the API's mapper.
        ObjectMapper mapper = JsonMapper.builder()
                .addModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .build();
        return new Jackson2JsonRedisSerializer<>(mapper, type);
    }

    /** While disconnected, fail at once instead of queueing commands until they time out. */
    @Bean
    LettuceClientConfigurationBuilderCustomizer failFast(RedisProperties redis) {
        // Replaces Boot's client options, so its two timeouts are repeated here
        return builder -> builder.clientOptions(ClientOptions.builder()
                .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
                .socketOptions(SocketOptions.builder().connectTimeout(redis.getConnectTimeout()).build())
                .timeoutOptions(TimeoutOptions.enabled())
                .build());
    }
}
