package com.synix.uwait_backend.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lightweight retry with exponential backoff and per-service circuit breaker
 * for transient external dependency failures (e.g. SendGrid, Cloudflare R2).
 */
public final class ResilienceHelper {

    private static final Logger log = LoggerFactory.getLogger(ResilienceHelper.class);

    private static final int FAILURE_THRESHOLD = 5;
    private static final long OPEN_DURATION_MS = 30_000L;

    private static final Map<String, CircuitState> CIRCUITS = new ConcurrentHashMap<>();

    private ResilienceHelper() {}

    @FunctionalInterface
    public interface ThrowingSupplier<T> {
        T get() throws Exception;
    }

    private static final class CircuitState {
        final AtomicInteger consecutiveFailures = new AtomicInteger(0);
        final AtomicLong openUntilMs = new AtomicLong(0);
    }

    public static <T> T executeWithResilience(
            String serviceName,
            String operationName,
            int maxAttempts,
            long initialDelayMs,
            ThrowingSupplier<T> supplier
    ) throws Exception {
        CircuitState circuit = CIRCUITS.computeIfAbsent(serviceName, k -> new CircuitState());

        long now = System.currentTimeMillis();
        long openUntil = circuit.openUntilMs.get();
        if (openUntil > now) {
            log.warn("Circuit breaker OPEN for service='{}' during '{}' ({} ms remaining)",
                    serviceName, operationName, openUntil - now);
            throw new IllegalStateException("Dependent service '" + serviceName + "' is temporarily unavailable");
        }

        Exception lastException = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                T result = supplier.get();
                if (circuit.consecutiveFailures.get() > 0) {
                    log.info("Circuit breaker recovered for service='{}' on '{}'", serviceName, operationName);
                }
                circuit.consecutiveFailures.set(0);
                circuit.openUntilMs.set(0);
                return result;
            } catch (Exception ex) {
                lastException = ex;
                if (attempt < maxAttempts) {
                    long delay = initialDelayMs * (1L << (attempt - 1));
                    log.warn("Attempt {}/{} failed for service='{}' operation='{}' (retrying in {} ms): {}",
                            attempt, maxAttempts, serviceName, operationName, delay, ex.getMessage());
                    try {
                        Thread.sleep(delay);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw ex;
                    }
                }
            }
        }

        int failures = circuit.consecutiveFailures.incrementAndGet();
        if (failures >= FAILURE_THRESHOLD) {
            circuit.openUntilMs.set(System.currentTimeMillis() + OPEN_DURATION_MS);
            log.error("Circuit breaker TRIPPED OPEN for service='{}' after {} consecutive failures during '{}'",
                    serviceName, failures, operationName, lastException);
        }

        throw lastException;
    }
}

