package com.urlshortener.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

/**
 * Manages Redis cache-aside URL lookups and fixed-window IP rate limiting.
 */
@Slf4j
@Service
public class CacheService {

    private static final String URL_KEY_PREFIX = "url:";
    private static final String RATE_LIMIT_KEY_PREFIX = "rate_limit:";

    private static final DefaultRedisScript<Long> RATE_LIMIT_SCRIPT = new DefaultRedisScript<>(
            "local current = redis.call('INCR', KEYS[1]) "
                    + "if current == 1 then "
                    + "    redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1])) "
                    + "end "
                    + "return current",
            Long.class
    );

    private final RedisTemplate<String, String> redisTemplate;
    private final long defaultTtlDays;

    public CacheService(
            RedisTemplate<String, String> redisTemplate,
            @Value("${app.cache.default-ttl-days:30}") long defaultTtlDays) {
        this.redisTemplate = redisTemplate;
        this.defaultTtlDays = defaultTtlDays;
    }

    /**
     * Caches a shortCode -> originalUrl mapping with a TTL aligned to its expiration time.
     */
    public void cacheUrl(String shortCode, String originalUrl, LocalDateTime expiresAt) {
        Duration ttl = resolveTtl(expiresAt);
        if (ttl == null) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(URL_KEY_PREFIX + shortCode, originalUrl, ttl);
        } catch (DataAccessException ex) {
            log.warn("Failed to cache shortCode={} in Redis: {}", shortCode, ex.getMessage());
        }
    }

    /**
     * Retrieves a cached original URL by short code.
     */
    public Optional<String> getCachedUrl(String shortCode) {
        try {
            return Optional.ofNullable(redisTemplate.opsForValue().get(URL_KEY_PREFIX + shortCode));
        } catch (DataAccessException ex) {
            log.warn("Redis read failed for shortCode={}, falling back to DB: {}", shortCode, ex.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Evicts a short URL entry from Redis.
     */
    public void evictUrl(String shortCode) {
        try {
            redisTemplate.delete(URL_KEY_PREFIX + shortCode);
        } catch (DataAccessException ex) {
            log.warn("Failed to evict shortCode={} from Redis: {}", shortCode, ex.getMessage());
        }
    }

    /**
     * Atomically increments the request counter for the given client IP and checks
     * whether the configured fixed-window limit has been exceeded.
     *
     * @return true if the request exceeds {@code maxRequests} within {@code windowSeconds}
     */
    public boolean isRateLimited(String clientIp, int maxRequests, long windowSeconds) {
        String key = RATE_LIMIT_KEY_PREFIX + clientIp;
        try {
            Long currentCount = redisTemplate.execute(
                    RATE_LIMIT_SCRIPT,
                    Collections.singletonList(key),
                    String.valueOf(windowSeconds)
            );
            return currentCount != null && currentCount > maxRequests;
        } catch (DataAccessException ex) {
            log.warn("Redis rate-limit check failed for ip={}, failing open: {}", clientIp, ex.getMessage());
            return false;
        }
    }

    private Duration resolveTtl(LocalDateTime expiresAt) {
        if (expiresAt == null) {
            return Duration.ofDays(defaultTtlDays);
        }
        Duration remaining = Duration.between(LocalDateTime.now(), expiresAt);
        if (remaining.isZero() || remaining.isNegative()) {
            return null;
        }
        return remaining;
    }
}
