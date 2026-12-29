package com.booking.security;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.UUID;

/**
 * Tracks valid refresh token JTIs in Redis for rotation and immediate revocation.
 */
@Service
public class RefreshTokenStore {

    private static final String KEY_PREFIX = "refresh:";
    private final StringRedisTemplate redisTemplate;

    public RefreshTokenStore(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public void store(String jti, UUID tenantId, UUID userId, long ttlSeconds) {
        redisTemplate.opsForValue().set(
                KEY_PREFIX + jti,
                tenantId + ":" + userId,
                Duration.ofSeconds(ttlSeconds)
        );
    }

    public boolean exists(String jti, UUID tenantId, UUID userId) {
        String value = redisTemplate.opsForValue().get(KEY_PREFIX + jti);
        return (tenantId + ":" + userId).equals(value);
    }

    public void revoke(String jti) {
        redisTemplate.delete(KEY_PREFIX + jti);
    }
}
