package com.synix.uwait_backend.util;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RateLimiterTest {

    @BeforeEach
    void clear() {
        RateLimiter.reset();
    }

    @Test
    void allowsUpToTheLimitThenBlocks() {
        for (int i = 0; i < 20; i++) {
            assertTrue(RateLimiter.tryAcquire("register:1.2.3.4", 20, 60_000));
        }
        assertFalse(RateLimiter.tryAcquire("register:1.2.3.4", 20, 60_000));
    }

    @Test
    void eachVisitorHasHisOwnLimit() {
        for (int i = 0; i < 3; i++) {
            RateLimiter.tryAcquire("a", 3, 60_000);
        }
        assertFalse(RateLimiter.tryAcquire("a", 3, 60_000));
        assertTrue(RateLimiter.tryAcquire("b", 3, 60_000));
    }

    @Test
    void allowsAgainAfterTheWindow() throws InterruptedException {
        assertTrue(RateLimiter.tryAcquire("w", 1, 50));
        assertFalse(RateLimiter.tryAcquire("w", 1, 50));
        Thread.sleep(80);
        assertTrue(RateLimiter.tryAcquire("w", 1, 50));
    }
}
