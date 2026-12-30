package com.synix.uwait_backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** The "enter your WhatsApp number" form on the landing page. The message is optional. */
@Setter
@Getter
public class ContactRequest {

    /** A 10-digit Indian mobile number (6-9 first), with or without +91 / 91 / 0; spaces and dashes are allowed. */
    @NotBlank(message = "Phone is required")
    @Size(max = 25, message = "Please enter a valid 10-digit WhatsApp number")
    @Pattern(regexp = "^(?:\\+91|91|0)?[6-9]\\d{9}$", message = "Please enter a valid 10-digit WhatsApp number")
    private String phone;

    @Size(max = 500, message = "Message must not exceed 500 characters")
    private String message;

    public void setPhone(String phone) {
        // spaces, dashes and brackets are only for reading: keep just the number
        this.phone = phone == null ? null : phone.replaceAll("[\\s\\-().]", "");
    }

    public void setMessage(String message) {
        this.message = message == null ? null : message.trim();
    }
}
