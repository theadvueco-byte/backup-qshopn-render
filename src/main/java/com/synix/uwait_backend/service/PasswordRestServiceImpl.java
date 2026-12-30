package com.synix.uwait_backend.service;

import com.synix.uwait_backend.dto.OtpVerifyRequest;
import com.synix.uwait_backend.dto.ResetPasswordRequest;
import com.synix.uwait_backend.model.EmailOtp;
import com.synix.uwait_backend.model.User;
import com.synix.uwait_backend.repository.EmailOtpRepository;
import com.synix.uwait_backend.repository.UserRepository;
import com.synix.uwait_backend.service.emailsend.OtpMailSender;
import com.synix.uwait_backend.util.AsyncRunner;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.LocalDateTime;

/**
 * Forgot password: request a code -> verify the code -> set a new password.
 * - the answer to "request" is the same for every address (a registered address is never revealed);
 * - the code is for password reset only (a sign-up code can never reset a password);
 * - wrong guesses are counted and lock the account, like at sign-up;
 * - after the new password is saved the code is gone, so it cannot be used a second time.
 */
@Service
@RequiredArgsConstructor
public class PasswordRestServiceImpl implements PasswordResetService {

    private static final long CODE_VALID_MINUTES = 10;
    /** After the code is verified the owner has this long to set the new password. */
    private static final long RESET_WINDOW_MINUTES = 10;
    private static final long RESEND_WAIT_SECONDS = 30;
    private static final String BAD_CODE = "Invalid or expired OTP";

    private final UserRepository userRepo;
    private final EmailOtpRepository otpRepo;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;

    // OTP emails go through our own mailbox (SMTP)
    private final OtpMailSender otpMailSender;

    private final SecureRandom random = new SecureRandom();

    private static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase();
    }

    @Override
    @Transactional
    public void requestPasswordReset(String rawEmail) throws IOException {

        String email = normalize(rawEmail);
        User user = userRepo.findByEmailIgnoreCase(email).orElse(null);

        // Unknown or not verified: do nothing, and answer exactly as for a known address
        if (user == null || !user.isEnabled()) {
            return;
        }

        LocalDateTime now = LocalDateTime.now();
        EmailOtp last = otpRepo.findTopByUserOrderByExpiryTimeDesc(user).orElse(null);
        if (last != null && last.isResetCode()) {
            if (last.getLockedUntil() != null && last.getLockedUntil().isAfter(now)) {
                return; // locked after too many wrong codes
            }
            LocalDateTime createdAt = last.getExpiryTime().minusMinutes(CODE_VALID_MINUTES);
            if (!last.isVerified() && createdAt.plusSeconds(RESEND_WAIT_SECONDS).isAfter(now)) {
                return; // one new code every 30 seconds: the one just sent is still good
            }
        }

        // Old codes (sign-up codes and earlier reset codes) are removed
        otpRepo.deleteByUser(user);

        String otp = String.format("%06d", random.nextInt(1_000_000));

        EmailOtp emailOtp = new EmailOtp();
        emailOtp.setOtp(otp);
        emailOtp.setPurpose("RESET");
        emailOtp.setExpiryTime(now.plusMinutes(CODE_VALID_MINUTES));
        emailOtp.setVerified(false);
        emailOtp.setAttempts(0);
        emailOtp.setUser(user);
        otpRepo.save(emailOtp);

        String subject = "Password Reset OTP - Qshopn";
        String body =
                "Dear User,\n\n" +
                        "Your OTP for resetting your password is:\n\n" +
                        otp + "\n\n" +
                        "This OTP is valid for " + CODE_VALID_MINUTES + " minutes.\n" +
                        "If you did not request this, please ignore this email.\n\n" +
                        "Regards,\n" +
                        "TheAdvue Qshopn Support Team";

        final String to = user.getEmail();
        // Send in the background so the user is not kept waiting for the email service
        AsyncRunner.run("password-reset-email", () -> otpMailSender.send(to, subject, body));
    }

    // noRollbackFor: the wrong-guess count must be saved even though an error is thrown
    @Override
    @Transactional(noRollbackFor = RuntimeException.class)
    public void verifyOtp(OtpVerifyRequest req) {

        User user = userRepo.findByEmailIgnoreCase(normalize(req.getEmail()))
                .orElseThrow(() -> new RuntimeException(BAD_CODE));

        EmailOtp otp = otpRepo.findTopByUserOrderByExpiryTimeDesc(user)
                .filter(EmailOtp::isResetCode)
                .orElseThrow(() -> new RuntimeException(BAD_CODE));

        LocalDateTime now = LocalDateTime.now();

        if (otp.getLockedUntil() != null && otp.getLockedUntil().isAfter(now)) {
            throw new RuntimeException(OtpServiceImpl.lockedMessage(otp.getLockedUntil(), now));
        }
        if (otp.isVerified()) {
            throw new RuntimeException("OTP already used");
        }
        if (otp.getExpiryTime().isBefore(now)) {
            throw new RuntimeException("OTP expired. Please request a new code");
        }

        if (!otp.getOtp().equals(req.getOtp())) {
            int attempts = otp.attemptCount() + 1;
            otp.setAttempts(attempts);
            if (attempts >= OtpServiceImpl.MAX_WRONG_ATTEMPTS) {
                otp.setLockedUntil(now.plusMinutes(OtpServiceImpl.LOCK_MINUTES));
                otpRepo.save(otp);
                throw new RuntimeException("Too many wrong attempts. Please try again after " + OtpServiceImpl.LOCK_MINUTES + " minutes");
            }
            otpRepo.save(otp);
            int left = OtpServiceImpl.MAX_WRONG_ATTEMPTS - attempts;
            throw new RuntimeException("Invalid OTP. " + left + (left == 1 ? " attempt" : " attempts") + " left");
        }

        // The code is right: the owner now has a short time to choose the new password
        otp.setVerified(true);
        otp.setExpiryTime(now.plusMinutes(RESET_WINDOW_MINUTES));
        otpRepo.save(otp);
    }

    @Override
    @Transactional(noRollbackFor = RuntimeException.class)
    public void resetPassword(ResetPasswordRequest req) {

        if (!req.getNewPassword().equals(req.getConfirmPassword())) {
            throw new RuntimeException("Passwords do not match");
        }

        User user = userRepo.findByEmailIgnoreCase(normalize(req.getEmail()))
                .orElseThrow(() -> new RuntimeException(BAD_CODE));

        // Only a password-reset code that was verified a moment ago, and is this same code, can change the password.
        // (A sign-up code that was verified long ago must never work here.)
        EmailOtp otp = otpRepo.findTopByUserOrderByExpiryTimeDesc(user)
                .filter(EmailOtp::isResetCode)
                .orElseThrow(() -> new RuntimeException(BAD_CODE));

        if (!otp.isVerified()) {
            throw new RuntimeException("OTP not verified");
        }
        if (otp.getExpiryTime().isBefore(LocalDateTime.now())) {
            throw new RuntimeException("OTP expired. Please request a new code");
        }
        if (!otp.getOtp().equals(req.getOtp())) {
            throw new RuntimeException(BAD_CODE);
        }

        user.setPassword(passwordEncoder.encode(req.getNewPassword()));
        userRepo.save(user);

        // The code is used up, and the owner is signed out of every device
        otpRepo.deleteByUser(user);
        refreshTokenService.revokeAllForUser(user.getEmail());
    }
}
