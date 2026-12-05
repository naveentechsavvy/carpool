package com.carpooling.security;

import com.carpooling.exception.ApiException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Fixed-window counters in Valkey. Keys expire on their own, so nothing needs cleaning up.
 * Used for login, OTP and registration endpoints.
 */
@Component
public class RateLimiter {

    private static final String PREFIX = "carpool:rl:";

    private final StringRedisTemplate redis;

    public RateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** Counts this attempt and throws 429 when the limit for the window is exceeded. */
    public void hit(String key, int limit, Duration window) {
        long count = increment(key, window);
        if (count > limit) {
            throw ApiException.tooManyRequests();
        }
    }

    /** Throws 429 if the counter is already at the limit, without counting. */
    public void checkNotBlocked(String key, int limit) {
        String value = redis.opsForValue().get(PREFIX + key);
        if (value != null && Long.parseLong(value) >= limit) {
            throw ApiException.tooManyRequests();
        }
    }

    public long increment(String key, Duration window) {
        String full = PREFIX + key;
        Long count = redis.opsForValue().increment(full);
        if (count != null && count == 1L) {
            redis.expire(full, window);
        }
        return count == null ? 0 : count;
    }

    public void reset(String key) {
        redis.delete(PREFIX + key);
    }
}
