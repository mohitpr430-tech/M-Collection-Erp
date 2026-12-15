package com.mcollection.erp.shared.ratelimit;

import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Fixed-window in-memory rate limiter used for authentication and public
 * endpoints. Phase 1 scope: single node. The interface is the seam for a
 * Redis-backed limiter when the app is horizontally scaled.
 */
@Service
public class RateLimiter {

    private record Window(long windowStart, AtomicLong count) {}

    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    /** @return true when the action is allowed under limit/min; records the attempt. */
    public boolean tryAcquire(String key, int limitPerMinute) {
        long now = System.currentTimeMillis() / 60_000L;
        Window w = windows.compute(key, (k, old) -> old == null || old.windowStart() != now
                ? new Window(now, new AtomicLong(0)) : old);
        return w.count().incrementAndGet() <= limitPerMinute;
    }

    /** Cleanup of stale windows; called opportunistically. */
    public void evictStale() {
        long now = System.currentTimeMillis() / 60_000L;
        windows.entrySet().removeIf(e -> e.getValue().windowStart() < now - 2);
    }
}
