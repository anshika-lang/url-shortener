package com.urlshortener.exception;

/**
 * Thrown when a client exceeds the configured URL creation rate limit.
 */
public class RateLimitExceededException extends RuntimeException {

    public RateLimitExceededException(String message) {
        super(message);
    }
}
