package com.synix.uwait_backend.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Login tokens that were signed out. A token is a signed text that stays valid until it expires (15 minutes),
 * so on logout we remember it here and the filter refuses it with 401 from then on.
 * Only a short fingerprint of the token is kept, and entries disappear when the token would have expired anyway.
 */
public final class TokenDenylist {

    private static final Map<String, Long> REVOKED = new ConcurrentHashMap<>();

    private TokenDenylist() {}

    public static void revoke(String jwt, long expiresAtMillis) {
        if (jwt == null || jwt.isBlank()) {
            return;
        }
        purge();
        REVOKED.put(fingerprint(jwt), expiresAtMillis);
    }

    public static boolean isRevoked(String jwt) {
        if (jwt == null || jwt.isBlank()) {
            return false;
        }
        Long until = REVOKED.get(fingerprint(jwt));
        return until != null && until >= System.currentTimeMillis();
    }

    public static void reset() {
        REVOKED.clear();
    }

    private static void purge() {
        if (REVOKED.size() < 500) {
            return;
        }
        long now = System.currentTimeMillis();
        REVOKED.entrySet().removeIf(e -> e.getValue() < now);
    }

    private static String fingerprint(String jwt) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(jwt.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
