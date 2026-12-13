package com.urlshortener.exception;

/**
 * Thrown when a requested short code does not exist in storage.
 */
public class UrlNotFoundException extends RuntimeException {

    public UrlNotFoundException(String message) {
        super(message);
    }
}
