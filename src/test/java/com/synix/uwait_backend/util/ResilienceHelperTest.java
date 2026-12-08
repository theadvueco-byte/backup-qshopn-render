package com.synix.uwait_backend.util;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ResilienceHelperTest {

    @Test
    void retriesTransientFailureAndSucceeds() throws Exception {
        AtomicInteger attempts = new AtomicInteger(0);

        String result = ResilienceHelper.executeWithResilience(
                "test-retry-service",
                "op",
                3,
                10L,
                () -> {
                    if (attempts.incrementAndGet() < 3) {
                        throw new RuntimeException("transient error");
                    }
                    return "ok";
                }
        );

        assertEquals("ok", result);
        assertEquals(3, attempts.get());
    }

    @Test
    void circuitBreakerOpensAfterConsecutiveFailures() {
        String service = "test-cb-service-" + System.nanoTime();

        for (int i = 0; i < 5; i++) {
            assertThrows(RuntimeException.class, () ->
                    ResilienceHelper.executeWithResilience(service, "failOp", 1, 1L, () -> {
                        throw new RuntimeException("downstream down");
                    })
            );
        }

        // Next call should fail fast due to open circuit breaker
        IllegalStateException cbEx = assertThrows(IllegalStateException.class, () ->
                ResilienceHelper.executeWithResilience(service, "failOp", 1, 1L, () -> "should-not-run")
        );
        assertTrue(cbEx.getMessage().contains("temporarily unavailable"));
    }
}

