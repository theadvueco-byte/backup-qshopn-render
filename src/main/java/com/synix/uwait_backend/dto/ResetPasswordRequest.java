package com.synix.uwait_backend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ResetPasswordRequest{
    @NotBlank(message = "Email is required")
    @Email(message = "Invalid email format")
    private String email;

    /** The code that was verified in the step before: the reset only works together with it. */
    @NotBlank(message = "OTP is required")
    @Pattern(regexp = "^\\d{6}$", message = "OTP must be 6 digits")
    private String otp;

    @NotBlank(message = "New password is required")
    @Size(min = 8, max = 64, message = "Password must be 8 to 64 characters")
    @Pattern(regexp = RegisterRequest.PASSWORD_REGEX,
            message = "Password needs a capital letter, a small letter, a number and a symbol")
    private String newPassword;

    /** Must be the same as the new password. */
    @NotBlank(message = "Confirm password is required")
    private String confirmPassword;

    public void setEmail(String email) {
        this.email = email == null ? null : email.trim();
    }
}

