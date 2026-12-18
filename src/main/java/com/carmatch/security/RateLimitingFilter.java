package com.carmatch.security;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class RateLimitingFilter extends OncePerRequestFilter {

    private static final int MAX_BUCKETS = 10_000;

    // One bucket per (client IP + endpoint). When full, the one unused for longest is dropped,
    // so many different addresses cannot use up the memory.
    private final Map<String, Bucket> buckets = Collections.synchronizedMap(
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Bucket> eldest) {
                    return size() > MAX_BUCKETS;
                }
            });

    private final ClientIpResolver clientIp;

    public RateLimitingFilter(ClientIpResolver clientIp) {
        this.clientIp = clientIp;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {

        // Decoded, like Spring does when it picks the controller: /log%69n is /login too
        String path = UrlPathHelper.defaultInstance.getPathWithinApplication(request);
        Bandwidth limit = resolveLimit(path);

        // Not one of our rate-limited auth endpoints — pass straight through.
        if (limit == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String bucketKey = clientIp.resolve(request) + ":" + path;

        Bucket bucket = buckets.computeIfAbsent(bucketKey,
                key -> Bucket.builder().addLimit(limit).build());

        if (bucket.tryConsume(1)) {
            filterChain.doFilter(request, response);
        } else {
            JsonErrors.write(response, 429,
                    "Too many requests. Please wait a moment and try again.");
        }
    }

    // Maps each auth endpoint to its own rate limit. Returns null for
    // any path that shouldn't be rate-limited at all.
    private Bandwidth resolveLimit(String path) {
        return switch (path) {
            case "/api/auth/login" ->
                    Bandwidth.builder().capacity(5)
                            .refillGreedy(5, Duration.ofMinutes(1)).build();
            case "/api/auth/register" ->
                    Bandwidth.builder().capacity(10)
                            .refillGreedy(10, Duration.ofHours(1)).build();
            case "/api/auth/resend-otp" ->
                    Bandwidth.builder().capacity(3)
                            .refillGreedy(3, Duration.ofMinutes(10)).build();
            case "/api/auth/verify-otp" ->
                    Bandwidth.builder().capacity(10)
                            .refillGreedy(10, Duration.ofMinutes(10)).build();
            case "/api/auth/refresh" ->
                    Bandwidth.builder().capacity(20)
                            .refillGreedy(20, Duration.ofMinutes(1)).build();
            default -> null;
        };
    }
}
