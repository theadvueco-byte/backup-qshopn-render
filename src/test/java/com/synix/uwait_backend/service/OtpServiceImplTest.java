package com.synix.uwait_backend.service;

import com.synix.uwait_backend.dto.OtpVerifyRequest;
import com.synix.uwait_backend.model.EmailOtp;
import com.synix.uwait_backend.model.User;
import com.synix.uwait_backend.repository.EmailOtpRepository;
import com.synix.uwait_backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OtpServiceImplTest {

    @Mock private EmailOtpRepository otpRepo;
    @Mock private UserRepository userRepo;
    @InjectMocks private OtpServiceImpl service;

    private User user;
    private EmailOtp otp;

    private static OtpVerifyRequest request(String email, String code) {
        OtpVerifyRequest r = new OtpVerifyRequest();
        r.setEmail(email);
        r.setOtp(code);
        return r;
    }

    @BeforeEach
    void setUp() {
        user = new User();
        user.setEmail("asha@example.com");
        otp = new EmailOtp();
        otp.setUser(user);
        otp.setOtp("123456");
        otp.setExpiryTime(LocalDateTime.now().plusMinutes(5));
        when(userRepo.findByEmailIgnoreCase("asha@example.com")).thenReturn(Optional.of(user));
        when(otpRepo.findTopByUserOrderByExpiryTimeDesc(user)).thenReturn(Optional.of(otp));
    }

    @Test
    void rightCodeVerifiesTheAccount() {
        service.verifyOtp(request("asha@example.com", "123456"));
        assertTrue(user.isEnabled());
        assertTrue(otp.isVerified());
    }

    @Test
    void emailInCapitalsAndWithSpacesIsTheSameAccount() {
        service.verifyOtp(request("  ASHA@Example.COM ", "123456"));
        assertTrue(user.isEnabled());
    }

    @Test
    void wrongCodeCountsAttemptsAndTellsHowManyAreLeft() {
        RuntimeException e = assertThrows(RuntimeException.class, () -> service.verifyOtp(request("asha@example.com", "000000")));
        assertEquals("Invalid OTP. 4 attempts left", e.getMessage());
        assertEquals(1, otp.attemptCount());
        assertFalse(user.isEnabled());
        verify(otpRepo, atLeastOnce()).save(otp);
    }

    @Test
    void fifthWrongCodeLocksTheAccountForTenMinutes() {
        otp.setAttempts(4);
        RuntimeException e = assertThrows(RuntimeException.class, () -> service.verifyOtp(request("asha@example.com", "000000")));
        assertTrue(e.getMessage().startsWith("Too many wrong attempts"));
        assertNotNull(otp.getLockedUntil());
        assertTrue(otp.getLockedUntil().isAfter(LocalDateTime.now().plusMinutes(9)));
    }

    @Test
    void whileLockedEvenTheRightCodeIsRefused() {
        otp.setLockedUntil(LocalDateTime.now().plusMinutes(8));
        RuntimeException e = assertThrows(RuntimeException.class, () -> service.verifyOtp(request("asha@example.com", "123456")));
        assertTrue(e.getMessage().startsWith("Too many wrong attempts"));
        assertFalse(user.isEnabled());
    }

    @Test
    void afterTheLockEndsTheRightCodeWorks() {
        otp.setLockedUntil(LocalDateTime.now().minusMinutes(1));
        service.verifyOtp(request("asha@example.com", "123456"));
        assertTrue(user.isEnabled());
    }

    @Test
    void expiredCodeIsRefused() {
        otp.setExpiryTime(LocalDateTime.now().minusSeconds(1));
        RuntimeException e = assertThrows(RuntimeException.class, () -> service.verifyOtp(request("asha@example.com", "123456")));
        assertTrue(e.getMessage().startsWith("OTP expired"));
    }

    @Test
    void usedCodeCannotBeUsedAgain() {
        service.verifyOtp(request("asha@example.com", "123456"));
        RuntimeException e = assertThrows(RuntimeException.class, () -> service.verifyOtp(request("asha@example.com", "123456")));
        assertEquals("OTP already used", e.getMessage());
    }
}
