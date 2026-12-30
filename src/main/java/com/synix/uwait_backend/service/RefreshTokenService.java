package com.synix.uwait_backend.service;

import com.synix.uwait_backend.model.RefreshToken;
import com.synix.uwait_backend.repository.RefreshTokenRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Issues, rotates, and revokes opaque refresh tokens with SHA-256 hashing at rest
 * and automatic reuse detection.
 */
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);
    private static final int REFRESH_TTL_DAYS = 7;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final RefreshTokenRepository refreshTokenRepository;

    public record RotatedToken(String rawRefreshToken, String userEmail, String userRole) {}

    @Transactional
    public String issueRefreshToken(String email, String role) {
        String rawToken = generateOpaqueToken();
        String hash = sha256(rawToken);

        RefreshToken entity = RefreshToken.builder()
                .tokenHash(hash)
                .userEmail(email)
                .userRole(role)
                .expiresAt(LocalDateTime.now().plusDays(REFRESH_TTL_DAYS))
                .revoked(false)
                .createdAt(LocalDateTime.now())
                .build();

        refreshTokenRepository.save(entity);
        log.debug("Issued new refresh token for user={}", email);
        return rawToken;
    }

    @Transactional
    public RotatedToken rotateRefreshToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new RuntimeException("Unauthorized: Missing refresh token");
        }

        String hash = sha256(rawToken);
        RefreshToken existing = refreshTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> new RuntimeException("Unauthorized: Invalid refresh token"));

        if (existing.isRevoked()) {
            // Reuse detected: revoke entire token family for this user
            log.warn("Refresh token reuse detected for user={}; revoking all active tokens", existing.getUserEmail());
            refreshTokenRepository.revokeAllActiveByUserEmail(existing.getUserEmail());
            throw new RuntimeException("Unauthorized: Refresh token has been revoked");
        }

        if (existing.getExpiresAt().isBefore(LocalDateTime.now())) {
            existing.setRevoked(true);
            refreshTokenRepository.save(existing);
            throw new RuntimeException("Unauthorized: Refresh token expired");
        }

        String newRawToken = generateOpaqueToken();
        String newHash = sha256(newRawToken);

        existing.setRevoked(true);
        existing.setReplacedByTokenHash(newHash);
        refreshTokenRepository.save(existing);

        RefreshToken replacement = RefreshToken.builder()
                .tokenHash(newHash)
                .userEmail(existing.getUserEmail())
                .userRole(existing.getUserRole())
                .expiresAt(LocalDateTime.now().plusDays(REFRESH_TTL_DAYS))
                .revoked(false)
                .createdAt(LocalDateTime.now())
                .build();

        refreshTokenRepository.save(replacement);
        log.info("Rotated refresh token for user={}", existing.getUserEmail());
        return new RotatedToken(newRawToken, existing.getUserEmail(), existing.getUserRole());
    }

    @Transactional
    public void revokeByRawToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) return;
        String hash = sha256(rawToken);
        refreshTokenRepository.findByTokenHash(hash).ifPresent(token -> {
            token.setRevoked(true);
            refreshTokenRepository.save(token);
            log.info("Revoked refresh token for user={}", token.getUserEmail());
        });
    }

    /** Signs the user out everywhere (used after a password reset). */
    @Transactional
    public void revokeAllForUser(String email) {
        if (email == null || email.isBlank()) return;
        refreshTokenRepository.revokeAllActiveByUserEmail(email);
    }

    private String generateOpaqueToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}

