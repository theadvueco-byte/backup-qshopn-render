package com.synix.uwait_backend.service;

import com.synix.uwait_backend.dto.OtpVerifyRequest;
import com.synix.uwait_backend.model.EmailOtp;
import com.synix.uwait_backend.model.User;
import com.synix.uwait_backend.repository.EmailOtpRepository;
import com.synix.uwait_backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class OtpServiceImpl implements OtpService {

    /** Wrong guesses allowed for one code. */
    public static final int MAX_WRONG_ATTEMPTS = 5;
    /** How long the account is blocked after that. */
    public static final long LOCK_MINUTES = 10;

    private final EmailOtpRepository otpRepo;
    private final UserRepository userRepo;

    // noRollbackFor: the wrong-attempt count must be saved even though an error is thrown
    @Transactional(noRollbackFor = RuntimeException.class)
    @Override
    public void verifyOtp(OtpVerifyRequest request) {

        String email = request.getEmail() == null ? "" : request.getEmail().trim().toLowerCase();

        User user = userRepo.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new RuntimeException("User not found"));

        EmailOtp emailOtp = otpRepo
                .findTopByUserOrderByExpiryTimeDesc(user)
                .filter(code -> !code.isResetCode()) // a password-reset code cannot verify an account
                .orElseThrow(() -> new RuntimeException("OTP not found"));

        LocalDateTime now = LocalDateTime.now();

        if (emailOtp.getLockedUntil() != null && emailOtp.getLockedUntil().isAfter(now)) {
            throw new RuntimeException(lockedMessage(emailOtp.getLockedUntil(), now));
        }

        if (emailOtp.isVerified()) {
            throw new RuntimeException("OTP already used");
        }

        if (emailOtp.getExpiryTime().isBefore(now)) {
            throw new RuntimeException("OTP expired. Please request a new code");
        }

        if (!emailOtp.getOtp().equals(request.getOtp())) {
            int attempts = emailOtp.attemptCount() + 1;
            emailOtp.setAttempts(attempts);
            if (attempts >= MAX_WRONG_ATTEMPTS) {
                emailOtp.setLockedUntil(now.plusMinutes(LOCK_MINUTES));
                otpRepo.save(emailOtp);
                throw new RuntimeException("Too many wrong attempts. Please try again after " + LOCK_MINUTES + " minutes");
            }
            otpRepo.save(emailOtp);
            int left = MAX_WRONG_ATTEMPTS - attempts;
            throw new RuntimeException("Invalid OTP. " + left + (left == 1 ? " attempt" : " attempts") + " left");
        }

        emailOtp.setVerified(true);
        user.setEnabled(true);

        otpRepo.save(emailOtp);
        userRepo.save(user);
    }

    /** "Too many wrong attempts. Please try again after N minutes" */
    public static String lockedMessage(LocalDateTime lockedUntil, LocalDateTime now) {
        long minutes = Math.max(1, Duration.between(now, lockedUntil).toMinutes() + 1);
        return "Too many wrong attempts. Please try again after " + minutes + (minutes == 1 ? " minute" : " minutes");
    }
}
