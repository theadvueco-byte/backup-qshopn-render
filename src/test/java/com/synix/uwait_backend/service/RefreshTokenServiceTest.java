package com.synix.uwait_backend.service;

import com.synix.uwait_backend.model.RefreshToken;
import com.synix.uwait_backend.repository.RefreshTokenRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    private RefreshTokenService service;

    @BeforeEach
    void setUp() {
        service = new RefreshTokenService(refreshTokenRepository);
    }

    @Test
    void issueRefreshTokenStoresSha256HashNotRawToken() {
        when(refreshTokenRepository.save(any(RefreshToken.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        String rawToken = service.issueRefreshToken("owner@qshopn.com", "CLIENT");

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(captor.capture());
        RefreshToken saved = captor.getValue();

        assertNotNull(rawToken);
        assertFalse(rawToken.isBlank());
        assertNotEquals(rawToken, saved.getTokenHash());
        assertEquals(64, saved.getTokenHash().length()); // SHA-256 hex
        assertEquals("owner@qshopn.com", saved.getUserEmail());
        assertEquals("CLIENT", saved.getUserRole());
        assertFalse(saved.isRevoked());
        assertTrue(saved.getExpiresAt().isAfter(LocalDateTime.now().plusDays(6)));
    }

    @Test
    void rotateRefreshTokenRevokesOldAndIssuesNew() {
        when(refreshTokenRepository.save(any(RefreshToken.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        String raw1 = service.issueRefreshToken("owner@qshopn.com", "CLIENT");

        ArgumentCaptor<RefreshToken> saveCaptor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(saveCaptor.capture());
        RefreshToken stored1 = saveCaptor.getValue();

        when(refreshTokenRepository.findByTokenHash(stored1.getTokenHash()))
                .thenReturn(Optional.of(stored1));

        RefreshTokenService.RotatedToken rotated = service.rotateRefreshToken(raw1);

        assertNotEquals(raw1, rotated.rawRefreshToken());
        assertEquals("owner@qshopn.com", rotated.userEmail());
        assertEquals("CLIENT", rotated.userRole());
        assertTrue(stored1.isRevoked());
        assertNotNull(stored1.getReplacedByTokenHash());
    }

    @Test
    void rotateRevokedTokenDetectsReuseAndRevokesAllUserTokens() {
        RefreshToken revokedToken = RefreshToken.builder()
                .tokenHash("somehash")
                .userEmail("victim@qshopn.com")
                .userRole("CLIENT")
                .revoked(true)
                .expiresAt(LocalDateTime.now().plusDays(5))
                .createdAt(LocalDateTime.now())
                .build();

        when(refreshTokenRepository.findByTokenHash(anyString()))
                .thenReturn(Optional.of(revokedToken));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.rotateRefreshToken("reused-raw-token"));

        assertTrue(ex.getMessage().toLowerCase().contains("revoked"));
        verify(refreshTokenRepository).revokeAllActiveByUserEmail("victim@qshopn.com");
    }

    @Test
    void rotateExpiredTokenThrowsUnauthorized() {
        RefreshToken expired = RefreshToken.builder()
                .tokenHash("expiredhash")
                .userEmail("owner@qshopn.com")
                .userRole("CLIENT")
                .revoked(false)
                .expiresAt(LocalDateTime.now().minusMinutes(5))
                .createdAt(LocalDateTime.now().minusDays(8))
                .build();

        when(refreshTokenRepository.findByTokenHash(anyString()))
                .thenReturn(Optional.of(expired));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.rotateRefreshToken("expired-raw-token"));

        assertTrue(ex.getMessage().toLowerCase().contains("expired"));
        assertTrue(expired.isRevoked());
    }
}

