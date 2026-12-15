package com.mcollection.erp.shared.ratelimit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RateLimiterTest {

    @Test
    void allowsUpToLimitThenBlocks() {
        RateLimiter limiter = new RateLimiter();
        String key = "login:1.2.3.4";
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.tryAcquire(key, 5), "attempt " + (i + 1) + " should pass");
        }
        assertFalse(limiter.tryAcquire(key, 5), "6th attempt must be blocked");
        assertTrue(limiter.tryAcquire("login:other", 5), "independent keys must not interfere");
    }
}
