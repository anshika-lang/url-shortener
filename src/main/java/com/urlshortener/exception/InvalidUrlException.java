package com.urlshortener.exception;

/**
 * Thrown when a submitted URL fails syntactic or protocol validation.
 */
public class InvalidUrlException extends RuntimeException {

    public InvalidUrlException(String message) {
        super(message);
    }
}
