package com.synix.uwait_backend.service;

import com.synix.uwait_backend.dto.OtpVerifyRequest;
import com.synix.uwait_backend.dto.ResetPasswordRequest;
import com.synix.uwait_backend.model.EmailOtp;
import com.synix.uwait_backend.model.User;
import com.synix.uwait_backend.repository.EmailOtpRepository;
import com.synix.uwait_backend.repository.UserRepository;
import com.synix.uwait_backend.service.emailsend.OtpMailSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PasswordResetServiceTest {

    @Mock private UserRepository userRepo;
    @Mock private EmailOtpRepository otpRepo;
    @Mock private RefreshTokenService refreshTokenService;
    @Mock private OtpMailSender otpMailSender;
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);

    private PasswordRestServiceImpl service;
    private User user;

    @BeforeEach
    void setUp() {
        service = new PasswordRestServiceImpl(userRepo, otpRepo, encoder, refreshTokenService, otpMailSender);
        user = new User();
        user.setEmail("asha@example.com");
        user.setEnabled(true);
        user.setPassword(encoder.encode("Old@1234"));
        when(userRepo.findByEmailIgnoreCase("asha@example.com")).thenReturn(Optional.of(user));
    }

    private EmailOtp code(String purpose, boolean verified, LocalDateTime expiry) {
        EmailOtp o = new EmailOtp();
        o.setUser(user);
        o.setOtp("123456");
        o.setPurpose(purpose);
        o.setVerified(verified);
        o.setExpiryTime(expiry);
        when(otpRepo.findTopByUserOrderByExpiryTimeDesc(user)).thenReturn(Optional.of(o));
        return o;
    }

    private static OtpVerifyRequest codeRequest(String code) {
        OtpVerifyRequest r = new OtpVerifyRequest();
        r.setEmail("asha@example.com");
        r.setOtp(code);
        return r;
    }

    private static ResetPasswordRequest reset(String otp, String pw, String confirm) {
        ResetPasswordRequest r = new ResetPasswordRequest();
        r.setEmail("asha@example.com");
        r.setOtp(otp);
        r.setNewPassword(pw);
        r.setConfirmPassword(confirm);
        return r;
    }

    // ----- requesting a code -----

    @Test
    void anUnknownEmailGetsNoCodeAndNoError() throws Exception {
        assertDoesNotThrow(() -> service.requestPasswordReset("nobody@example.com"));
        verify(otpRepo, never()).save(any());
    }

    @Test
    void anUnverifiedAccountGetsNoCodeAndNoError() throws Exception {
        user.setEnabled(false);
        assertDoesNotThrow(() -> service.requestPasswordReset("asha@example.com"));
        verify(otpRepo, never()).save(any());
    }

    @Test
    void aRegisteredEmailGetsAResetCodeOfSixDigits() throws Exception {
        when(otpRepo.findTopByUserOrderByExpiryTimeDesc(user)).thenReturn(Optional.empty());
        service.requestPasswordReset("  ASHA@example.com ");
        ArgumentCaptor<EmailOtp> saved = ArgumentCaptor.forClass(EmailOtp.class);
        verify(otpRepo).save(saved.capture());
        assertTrue(saved.getValue().isResetCode());
        assertTrue(saved.getValue().getOtp().matches("\\d{6}"));
        assertTrue(saved.getValue().getExpiryTime().isAfter(LocalDateTime.now().plusMinutes(4)));
        assertTrue(saved.getValue().getExpiryTime().isBefore(LocalDateTime.now().plusMinutes(6))); // valid for 5 minutes
    }

    @Test
    void asksAgainTooSoonDoNotSendAnotherCode() throws Exception {
        code("RESET", false, LocalDateTime.now().plusMinutes(10)); // created just now
        service.requestPasswordReset("asha@example.com");
        verify(otpRepo, never()).save(any());
    }

    // ----- verifying the code -----

    @Test
    void aSignUpCodeCannotBeUsedToVerifyAReset() {
        code(null, true, LocalDateTime.now().plusMinutes(5));
        RuntimeException e = assertThrows(RuntimeException.class, () -> service.verifyOtp(codeRequest("123456")));
        assertEquals("Invalid or expired OTP", e.getMessage());
    }

    @Test
    void aWrongCodeCountsAndTheFifthLocks() {
        EmailOtp o = code("RESET", false, LocalDateTime.now().plusMinutes(5));
        RuntimeException e = assertThrows(RuntimeException.class, () -> service.verifyOtp(codeRequest("000000")));
        assertEquals("Invalid OTP. 4 attempts left", e.getMessage());
        o.setAttempts(4);
        e = assertThrows(RuntimeException.class, () -> service.verifyOtp(codeRequest("000000")));
        assertTrue(e.getMessage().startsWith("Too many wrong attempts"));
        assertNotNull(o.getLockedUntil());
        e = assertThrows(RuntimeException.class, () -> service.verifyOtp(codeRequest("123456")));
        assertTrue(e.getMessage().startsWith("Too many wrong attempts"), "even the right code is refused while locked");
    }

    @Test
    void anExpiredCodeIsRefused() {
        code("RESET", false, LocalDateTime.now().minusSeconds(1));
        RuntimeException e = assertThrows(RuntimeException.class, () -> service.verifyOtp(codeRequest("123456")));
        assertTrue(e.getMessage().startsWith("OTP expired"));
    }

    @Test
    void theRightCodeIsVerifiedAndGivesAShortTimeToSetThePassword() {
        EmailOtp o = code("RESET", false, LocalDateTime.now().plusMinutes(3));
        service.verifyOtp(codeRequest("123456"));
        assertTrue(o.isVerified());
        assertTrue(o.getExpiryTime().isAfter(LocalDateTime.now().plusMinutes(9)));
    }

    // ----- setting the new password -----

    @Test
    void theOldSignUpCodeCannotResetAPassword() {
        // the account-takeover case: a sign-up code that was verified long ago must not work
        code(null, true, LocalDateTime.now().minusDays(30));
        RuntimeException e = assertThrows(RuntimeException.class, () -> service.resetPassword(reset("123456", "New@12345", "New@12345")));
        assertEquals("Invalid or expired OTP", e.getMessage());
        verify(userRepo, never()).save(any());
    }

    @Test
    void noResetWithoutAVerifiedCode() {
        code("RESET", false, LocalDateTime.now().plusMinutes(5));
        assertThrows(RuntimeException.class, () -> service.resetPassword(reset("123456", "New@12345", "New@12345")));
        verify(userRepo, never()).save(any());
    }

    @Test
    void noResetWithADifferentCode() {
        code("RESET", true, LocalDateTime.now().plusMinutes(5));
        assertThrows(RuntimeException.class, () -> service.resetPassword(reset("999999", "New@12345", "New@12345")));
        verify(userRepo, never()).save(any());
    }

    @Test
    void noResetAfterTheTimeIsOver() {
        code("RESET", true, LocalDateTime.now().minusSeconds(5));
        assertThrows(RuntimeException.class, () -> service.resetPassword(reset("123456", "New@12345", "New@12345")));
        verify(userRepo, never()).save(any());
    }

    @Test
    void passwordsThatDoNotMatchAreRefused() {
        code("RESET", true, LocalDateTime.now().plusMinutes(5));
        RuntimeException e = assertThrows(RuntimeException.class, () -> service.resetPassword(reset("123456", "New@12345", "New@12346")));
        assertEquals("Passwords do not match", e.getMessage());
        verify(userRepo, never()).save(any());
    }

    @Test
    void aGoodResetChangesThePasswordUsesUpTheCodeAndSignsOutEverywhere() {
        code("RESET", true, LocalDateTime.now().plusMinutes(5));
        service.resetPassword(reset("123456", "New@12345", "New@12345"));
        assertTrue(encoder.matches("New@12345", user.getPassword()));
        assertFalse(encoder.matches("Old@1234", user.getPassword()));
        verify(otpRepo).deleteByUser(user);
        verify(refreshTokenService).revokeAllForUser("asha@example.com");
    }
}
