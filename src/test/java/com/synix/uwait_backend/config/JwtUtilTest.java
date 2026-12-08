package com.synix.uwait_backend.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;

import static org.junit.jupiter.api.Assertions.*;

class JwtUtilTest {

    @Test
    void generatedTokenIsShortLivedAndContainsEmailAndRoleClaims() {
        JwtUtil jwtUtil = new JwtUtil();
        String token = jwtUtil.generateToken("admin@qshopn.com", "ADMIN");

        SecretKey key = Keys.hmacShaKeyFor(JwtConstant.SECRET_KEY.getBytes());
        Claims claims = Jwts.parserBuilder()
                .setSigningKey(key)
                .build()
                .parseClaimsJws(token)
                .getBody();

        assertEquals("admin@qshopn.com", claims.get("email", String.class));
        assertEquals("ROLE_ADMIN", claims.get("authorities", String.class));

        long ttlMs = claims.getExpiration().getTime() - claims.getIssuedAt().getTime();
        assertEquals(15 * 60 * 1000L, ttlMs);
    }
}

