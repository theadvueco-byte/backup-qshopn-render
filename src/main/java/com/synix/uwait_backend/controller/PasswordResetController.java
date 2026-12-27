package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.dto.OtpVerifyRequest;
import com.synix.uwait_backend.dto.ResetPasswordRequest;
import com.synix.uwait_backend.service.PasswordResetService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;

@RestController
@RequestMapping("/api/auth/password-reset")
@RequiredArgsConstructor
public class PasswordResetController {

    private final PasswordResetService resetService;

    private static void limit(jakarta.servlet.http.HttpServletRequest request, String name) {
        String forwarded = request.getHeader("X-Forwarded-For");
        String ip = forwarded != null && !forwarded.isBlank() ? forwarded.split(",")[0].trim() : request.getRemoteAddr();
        if (!com.synix.uwait_backend.util.RateLimiter.tryAcquire(name + ":" + ip, 20, 60_000L)) {
            throw new com.synix.uwait_backend.exception.TooManyRequestsException("Too many requests. Please wait a minute and try again");
        }
    }

    // The same answer for every address: it never says whether the email is registered.
    @PostMapping("/request")
    public ResponseEntity<?> requestOtp(@RequestParam String email, jakarta.servlet.http.HttpServletRequest http) throws IOException {
        limit(http, "reset-request");
        resetService.requestPasswordReset(email);
        return ResponseEntity.ok("If this email is registered, a code has been sent to it");
    }

    @PostMapping("/verify-otp")
    public ResponseEntity<?> verifyOtp(@Valid @RequestBody OtpVerifyRequest req, jakarta.servlet.http.HttpServletRequest http) {
        limit(http, "reset-verify");
        resetService.verifyOtp(req);
        return ResponseEntity.ok("OTP verified");
    }

    @PostMapping("/reset")
    public ResponseEntity<?> resetPassword(@Valid @RequestBody ResetPasswordRequest req, jakarta.servlet.http.HttpServletRequest http) {
        limit(http, "reset-password");
        resetService.resetPassword(req);
        return ResponseEntity.ok("Password reset successful");
    }

}

