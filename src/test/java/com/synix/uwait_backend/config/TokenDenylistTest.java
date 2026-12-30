package com.synix.uwait_backend.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TokenDenylistTest {

    @BeforeEach
    void clear() {
        TokenDenylist.reset();
    }

    @Test
    void aSignedOutTokenIsRefusedUntilItWouldHaveExpired() {
        String jwt = new JwtUtil().generateToken("asha@example.com", "CLIENT");
        assertFalse(TokenDenylist.isRevoked(jwt));
        TokenDenylist.revoke(jwt, System.currentTimeMillis() + 60_000);
        assertTrue(TokenDenylist.isRevoked(jwt));
        assertFalse(TokenDenylist.isRevoked(new JwtUtil().generateToken("other@example.com", "CLIENT")));
    }

    @Test
    void anOldEntryIsForgotten() {
        TokenDenylist.revoke("old-token", System.currentTimeMillis() - 1);
        assertFalse(TokenDenylist.isRevoked("old-token"));
    }

    @Test
    void blankTokensAreIgnored() {
        assertDoesNotThrow(() -> TokenDenylist.revoke(null, 1));
        assertFalse(TokenDenylist.isRevoked(null));
        assertFalse(TokenDenylist.isRevoked(""));
    }
}
