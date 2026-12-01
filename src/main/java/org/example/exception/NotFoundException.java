package org.example.exception;

/** Signals that a requested resource does not exist so the API can return HTTP 404. */
public class NotFoundException extends RuntimeException {
    public NotFoundException(String message) {
        super(message);
    }
}
