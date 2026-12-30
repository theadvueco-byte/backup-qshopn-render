package com.synix.uwait_backend.exception;

/** Thrown when a visitor sends too many requests in a short time (HTTP 429). */
public class TooManyRequestsException extends RuntimeException {
    public TooManyRequestsException(String message) {
        super(message);
    }
}
