package com.campusscout.limiter.exception;

import org.springframework.http.HttpStatus;

public class RateLimitException extends RuntimeException {

    private final HttpStatus status;

    public RateLimitException(HttpStatus status, String message) {
        this(status, message, null);
    }

    public RateLimitException(HttpStatus status, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
