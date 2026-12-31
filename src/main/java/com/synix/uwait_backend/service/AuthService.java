package com.synix.uwait_backend.service;


import com.synix.uwait_backend.dto.*;

import java.io.IOException;


public interface AuthService {

    void register(RegisterRequest req) throws IOException;


    String generateOtp(int length);

    /** Sends a new OTP to the email of a registered but not yet verified account. */
    void resendOtp(String email);


//    void sendOtpEmail(String toEmail, String otp);

    UserMeResponse getCurrentUser();

    LoginResponse login(LoginRequest request);

    String changePassword(ChangePasswordRequest req);
}

