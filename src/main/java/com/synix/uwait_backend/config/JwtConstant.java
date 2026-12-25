package com.synix.uwait_backend.config;

public class JwtConstant {
    /** Signs the login tokens. Never write it in the code: set JWT_SECRET in .env (32 characters or more). */
    public static final String SECRET_KEY = readSecret();

    public static final String JWT_HEADER = "Authorization";

    private static String readSecret() {
        String value = System.getProperty("JWT_SECRET", System.getenv("JWT_SECRET"));
        if (value == null || value.length() < 32) {
            throw new IllegalStateException("Set JWT_SECRET (at least 32 characters) in .env");
        }
        return value;
    }
}
