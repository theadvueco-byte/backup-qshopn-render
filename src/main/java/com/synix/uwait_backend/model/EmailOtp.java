package com.synix.uwait_backend.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Getter
@Setter
public class EmailOtp {

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getOtp() {
        return otp;
    }

    public void setOtp(String otp) {
        this.otp = otp;
    }

    public LocalDateTime getExpiryTime() {
        return expiryTime;
    }

    public void setExpiryTime(LocalDateTime expiryTime) {
        this.expiryTime = expiryTime;
    }

    public boolean isVerified() {
        return verified;
    }

    public void setVerified(boolean verified) {
        this.verified = verified;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String otp;

    private LocalDateTime expiryTime;

    private boolean verified;

    /** Wrong guesses made against this code (null on older rows means 0). */
    private Integer attempts = 0;

    /** After too many wrong guesses the account cannot try (or ask for a new code) until this time. */
    private LocalDateTime lockedUntil;

    /** "RESET" for a password-reset code; empty (older rows) or "REGISTER" for a sign-up code. */
    private String purpose;

    public boolean isResetCode() {
        return "RESET".equals(purpose);
    }

    public int attemptCount() {
        return attempts == null ? 0 : attempts;
    }

    @ManyToOne
    private User user;
}

