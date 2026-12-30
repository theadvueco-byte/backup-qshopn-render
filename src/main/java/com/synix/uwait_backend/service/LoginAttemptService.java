package com.synix.uwait_backend.service;

import com.synix.uwait_backend.exception.TooManyRequestsException;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocks logins for a while after too many wrong passwords.
 * The rule is the same for every address typed (known or not), so it does not show which accounts exist.
 */
@Service
public class LoginAttemptService {

    public static final int MAX_FAILURES = 5;
    public static final long LOCK_MILLIS = 10 * 60 * 1000L;
    /** Failures older than this are forgotten. */
    private static final long FAILURE_WINDOW_MILLIS = 15 * 60 * 1000L;

    private static final class State {
        int failures;
        long firstFailureAt;
        long lockedUntil;
    }

    private final Map<String, State> states = new ConcurrentHashMap<>();

    private static String key(String scope, String email) {
        return scope + ":" + (email == null ? "" : email.trim().toLowerCase());
    }

    /** Throws (429) while the address is locked. */
    public void assertNotLocked(String scope, String email) {
        State s = states.get(key(scope, email));
        if (s == null) {
            return;
        }
        long now = System.currentTimeMillis();
        synchronized (s) {
            if (s.lockedUntil > now) {
                long minutes = Math.max(1, (s.lockedUntil - now + 59_999) / 60_000);
                throw new TooManyRequestsException("Too many failed attempts. Please try again after " + minutes + (minutes == 1 ? " minute" : " minutes"));
            }
        }
    }

    public void recordFailure(String scope, String email) {
        long now = System.currentTimeMillis();
        if (states.size() > 20_000) {
            states.entrySet().removeIf(e -> e.getValue().lockedUntil < now && now - e.getValue().firstFailureAt > FAILURE_WINDOW_MILLIS);
        }
        State s = states.computeIfAbsent(key(scope, email), k -> new State());
        synchronized (s) {
            if (s.lockedUntil > now) {
                return;
            }
            if (s.failures == 0 || now - s.firstFailureAt > FAILURE_WINDOW_MILLIS || s.lockedUntil != 0) {
                s.failures = 0;
                s.firstFailureAt = now;
                s.lockedUntil = 0;
            }
            s.failures++;
            if (s.failures >= MAX_FAILURES) {
                s.lockedUntil = now + LOCK_MILLIS;
            }
        }
    }

    public void recordSuccess(String scope, String email) {
        states.remove(key(scope, email));
    }
}
