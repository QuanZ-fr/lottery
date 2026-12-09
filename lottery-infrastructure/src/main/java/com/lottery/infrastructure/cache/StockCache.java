package com.lottery.infrastructure.cache;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Redis counters for activity stock. INCR is atomic, so concurrent participations never oversell.
 */
@Component
public class StockCache {

    private final StringRedisTemplate redis;

    public StockCache(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void resetUsed(String key) {
        redis.opsForValue().set(key, "0");
    }

    /** Number of stock units already taken, or {@code null} when the counter does not exist. */
    public Long used(String key) {
        String value = redis.opsForValue().get(key);
        return value == null ? null : Long.valueOf(value);
    }

    public long take(String key) {
        return redis.opsForValue().increment(key);
    }

    public void giveBack(String key) {
        redis.opsForValue().decrement(key);
    }

    /**
     * Claims a single stock unit so that it can only be handed out once, until {@code ttl} expires.
     */
    public boolean claim(String key, Duration ttl) {
        return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, "1", ttl));
    }

    public void release(String key) {
        redis.delete(key);
    }
}
