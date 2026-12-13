package com.urlshortener.exception;

/**
 * Thrown when a short URL exists but has passed its configured expiration timestamp.
 */
public class UrlExpiredException extends RuntimeException {

    public UrlExpiredException(String message) {
        super(message);
    }
}
