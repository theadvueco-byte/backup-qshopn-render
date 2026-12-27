package com.synix.uwait_backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * Sign-up form. Rules (same as the page shows):
 * name 2-50 letters (spaces, dot, hyphen, apostrophe allowed), a valid email,
 * a password of 8-64 characters with a capital, a small letter, a number and a symbol,
 * and the captcha answer. The phone number is not asked at sign-up.
 */
@Getter
@Setter
public class RegisterRequest {

    public static final String NAME_REGEX = "^[\\p{L}\\p{M}][\\p{L}\\p{M} .'\u2019-]*$";
    public static final String EMAIL_REGEX =
            "^[A-Za-z0-9_%+-]+(?:\\.[A-Za-z0-9_%+-]+)*@(?:[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?\\.)+[A-Za-z]{2,24}$";
    public static final String PASSWORD_REGEX = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9\\s]).+$";

    @NotBlank(message = "Full name is required")
    @Size(min = 2, max = 50, message = "Full name must be 2 to 50 characters")
    @Pattern(regexp = NAME_REGEX, message = "Full name can only have letters, spaces, dot, hyphen and apostrophe")
    public String fullName;

    @NotBlank(message = "Email is required")
    @Size(max = 150, message = "Email must not exceed 150 characters")
    @Pattern(regexp = EMAIL_REGEX, message = "Please enter a valid email address")
    public String email;

    /** Optional: not asked at sign-up any more (the shop's WhatsApp number is added later). */
    @Size(max = 20, message = "Invalid phone number length")
    public String phone;

    @NotBlank(message = "Password is required")
    @Size(min = 8, max = 64, message = "Password must be 8 to 64 characters")
    @Pattern(regexp = PASSWORD_REGEX,
            message = "Password needs a capital letter, a small letter, a number and a symbol")
    public String password;

    @NotBlank(message = "Confirm password is required")
    public String confirmPassword;

    @NotBlank(message = "Please enter the code shown in the picture")
    public String captchaId;

    @NotBlank(message = "Please enter the code shown in the picture")
    public String captchaAnswer;

    // Names and emails are saved without the spaces around them
    public void setFullName(String fullName) {
        this.fullName = fullName == null ? null : fullName.trim();
    }

    public void setEmail(String email) {
        this.email = email == null ? null : email.trim();
    }
}
