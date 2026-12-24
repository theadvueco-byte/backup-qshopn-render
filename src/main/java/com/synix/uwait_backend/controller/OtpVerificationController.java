package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.dto.OtpVerifyRequest;
import com.synix.uwait_backend.service.AuthService;
import com.synix.uwait_backend.service.OtpService;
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

    @PostMapping("/verify-email-otp")
    public ResponseEntity<?> verifyEmailOtp(
            @Valid @RequestBody OtpVerifyRequest request) {

        otpService.verifyOtp(request);
        return ResponseEntity.ok(Map.of("message","Email verified successfully"));
    }

    /** Sends a new OTP to the email address (the OTP is only ever sent by email). */
    @PostMapping("/resend-otp")
    public ResponseEntity<?> resendOtp(@RequestBody Map<String, String> body) {

        authService.resendOtp(body.get("email"));
        return ResponseEntity.ok(Map.of("message", "A new OTP has been sent to your email"));
    }
}
