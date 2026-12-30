package com.synix.uwait_backend.util;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Small in-memory limiter: at most {@code max} calls per key in each time window.
 * Used for the public sign-up and OTP endpoints so one visitor cannot flood the inbox
 * or guess codes quickly. (It is per server, which is enough for a single instance.)
 */
public final class RateLimiter {

    private static final class Window {
        long start;
        int count;
    }

    private static final Map<String, Window> WINDOWS = new ConcurrentHashMap<>();

    private RateLimiter() {}

    /** @return true when the call is allowed, false when the limit for this window is used up. */
    public static boolean tryAcquire(String key, int max, long windowMillis) {
        long now = System.currentTimeMillis();
        if (WINDOWS.size() > 20_000) {
            WINDOWS.entrySet().removeIf(e -> now - e.getValue().start > windowMillis * 2);
        }
        Window w = WINDOWS.computeIfAbsent(key, k -> {
            Window created = new Window();
            created.start = now;
            return created;
        });
        synchronized (w) {
            if (now - w.start >= windowMillis) {
                w.start = now;
                w.count = 0;
            }
            if (w.count >= max) {
                return false;
            }
            w.count++;
            return true;
        }
    }

    /** Clears all counters (used by tests). */
    public static void reset() {
        WINDOWS.clear();
    }
}
