package com.urlshortener.exception;

/**
 * Thrown when a requested custom alias is already in use or reserved.
 */
public class AliasAlreadyExistsException extends RuntimeException {

    public AliasAlreadyExistsException(String message) {
        super(message);
    }
}
