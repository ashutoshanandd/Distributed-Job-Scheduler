package com.jobscheduler.worker;

import java.time.Duration;
import java.util.List;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Secondary, best-effort guard against double execution (SET key owner NX PX ttl).
 * MySQL's SKIP LOCKED claim is the source of truth; this only catches edge cases such as a slow job whose lease
 * expired while it was still running. If Redis is down we fail OPEN so Redis never becomes a single point of failure.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RedisLockService {

    private static final DefaultRedisScript<Long> UNLOCK = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redis;

    public boolean tryLock(String key, String owner, Duration ttl) {
        try {
            return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, owner, ttl));
        } catch (Exception e) {
            log.warn("Redis unavailable, skipping lock for {}: {}", key, e.getMessage());
            return true;
        }
    }

    /** Releases only if we still own it (compare-and-delete in Lua, so we never delete someone else's lock). */
    public void unlock(String key, String owner) {
        try {
            redis.execute(UNLOCK, List.of(key), owner);
        } catch (Exception e) {
            log.warn("Could not release Redis lock {}: {}", key, e.getMessage());
        }
    }
}
