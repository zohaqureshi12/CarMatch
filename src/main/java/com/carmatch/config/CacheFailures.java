package com.carmatch.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.interceptor.CacheOperationInvocationContext;
import org.springframework.cache.interceptor.CacheResolver;
import org.springframework.cache.interceptor.CacheableOperation;
import org.springframework.cache.support.NoOpCache;
import org.springframework.data.redis.serializer.SerializationException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Keeps a Redis problem from becoming an app problem. Errors are logged and the request
 * continues with the database. After an error, reads skip Redis for a while: requests that
 * each wait for a connection attempt would queue behind one another.
 *
 * Not used by {@code @Cacheable(sync = true)}, which bypasses the error handler.
 */
@Component
public class CacheFailures implements CacheErrorHandler, CacheResolver {

    private static final Logger log = LoggerFactory.getLogger(CacheFailures.class);
    private static final long WARN_EVERY = Duration.ofMinutes(1).toNanos();

    private final CacheManager caches;
    private final long pause;
    private final AtomicLong pausedUntil = new AtomicLong(System.nanoTime());
    private final AtomicLong nextWarning = new AtomicLong(System.nanoTime());

    public CacheFailures(CacheManager caches, @Value("${app.cache.pause-after-failure}") Duration pause) {
        this.caches = caches;
        this.pause = pause.toNanos();
    }

    @Override
    public Collection<? extends Cache> resolveCaches(CacheOperationInvocationContext<?> context) {
        // Only reads are skipped. An eviction is always tried, or old data could stay.
        boolean skip = context.getOperation() instanceof CacheableOperation
                && System.nanoTime() - pausedUntil.get() < 0;
        List<String> names = List.copyOf(context.getOperation().getCacheNames());
        return names.stream()
                .map(name -> skip ? new NoOpCache(name) : existing(name))
                .toList();
    }

    private Cache existing(String name) {
        Cache cache = caches.getCache(name);
        if (cache == null) {
            throw new IllegalArgumentException("No cache named " + name + ", see CacheConfig");
        }
        return cache;
    }

    @Override
    public void handleCacheGetError(RuntimeException e, Cache cache, Object key) {
        failed("read", cache, e);
    }

    @Override
    public void handleCachePutError(RuntimeException e, Cache cache, Object key, Object value) {
        failed("write", cache, e);
    }

    @Override
    public void handleCacheEvictError(RuntimeException e, Cache cache, Object key) {
        failed("evict", cache, e);
    }

    @Override
    public void handleCacheClearError(RuntimeException e, Cache cache) {
        failed("clear", cache, e);
    }

    private void failed(String action, Cache cache, RuntimeException e) {
        long now = System.nanoTime();
        // An entry that cannot be read is replaced by the next write. Redis itself is fine.
        if (!(e instanceof SerializationException)) {
            pausedUntil.set(now + pause);
        }
        long next = nextWarning.get();
        if (now - next >= 0 && nextWarning.compareAndSet(next, now + WARN_EVERY)) {
            log.warn("Cache {} failed on {} ({}), using the database instead",
                    action, cache.getName(), e.getClass().getSimpleName());
        } else {
            log.debug("Cache {} failed on {}", action, cache.getName(), e);
        }
    }
}
