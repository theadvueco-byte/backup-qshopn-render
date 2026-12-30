package com.synix.uwait_backend.service;

import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Proof that a customer opened an order with the OTP sent to the order's email.
 * After the OTP is verified the page gets a random token (valid 30 minutes, for this order and email only);
 * looking at the order or cancelling / returning it needs that token. Without it, knowing an order number
 * and an email address is not enough.
 */
@Component
public class OrderTrackAccess {

    static final long VALID_MILLIS = 30 * 60 * 1000L;

    private record Grant(Long orderId, String email, long expiresAt) {}

    private final Map<String, Grant> grants = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    /** @return a new token for this order and email */
    public String grant(Long orderId, String email) {
        purge();
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        grants.put(fingerprint(token), new Grant(orderId, normalize(email), System.currentTimeMillis() + VALID_MILLIS));
        return token;
    }

    /** Throws when the token is missing, expired, or was given for another order or email. */
    public void require(Long orderId, String email, String token) {
        if (!isValid(orderId, email, token)) {
            throw new RuntimeException("Please verify with the OTP sent to your email to continue");
        }
    }

    public boolean isValid(Long orderId, String email, String token) {
        if (token == null || token.isBlank() || orderId == null || email == null) {
            return false;
        }
        Grant g = grants.get(fingerprint(token.trim()));
        return g != null
                && g.expiresAt() >= System.currentTimeMillis()
                && g.orderId().equals(orderId)
                && g.email().equals(normalize(email));
    }

    public void reset() {
        grants.clear();
    }

    private void purge() {
        if (grants.size() < 1000) {
            return;
        }
        long now = System.currentTimeMillis();
        grants.entrySet().removeIf(e -> e.getValue().expiresAt() < now);
    }

    private static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase();
    }

    private static String fingerprint(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
