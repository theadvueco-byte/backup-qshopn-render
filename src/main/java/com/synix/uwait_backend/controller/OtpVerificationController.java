package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.dto.OtpVerifyRequest;
import com.synix.uwait_backend.service.AuthService;
import com.synix.uwait_backend.service.OtpService;
import com.synix.uwait_backend.exception.TooManyRequestsException;
import com.synix.uwait_backend.util.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/auth")
public class OtpVerificationController {

    @Autowired
    private OtpService otpService;

    @Autowired
    private AuthService authService;

    private static void limit(HttpServletRequest request, String name) {
        String forwarded = request.getHeader("X-Forwarded-For");
        String ip = forwarded != null && !forwarded.isBlank() ? forwarded.split(",")[0].trim() : request.getRemoteAddr();
        if (!RateLimiter.tryAcquire(name + ":" + ip, 20, 60_000L)) {
            throw new TooManyRequestsException("Too many requests. Please wait a minute and try again");
        }
    }

    @PostMapping("/verify-email-otp")
    public ResponseEntity<?> verifyEmailOtp(
            @Valid @RequestBody OtpVerifyRequest request, HttpServletRequest http) {

        limit(http, "verify-otp");
        otpService.verifyOtp(request);
        return ResponseEntity.ok(Map.of("message","Email verified successfully"));
    }

    /** Sends a new OTP to the email address (the OTP is only ever sent by email). */
    @PostMapping("/resend-otp")
    public ResponseEntity<?> resendOtp(@RequestBody Map<String, String> body, HttpServletRequest http) {

        limit(http, "resend-otp");
        authService.resendOtp(body.get("email"));
        return ResponseEntity.ok(Map.of("message", "A new OTP has been sent to your email"));
    }
}
