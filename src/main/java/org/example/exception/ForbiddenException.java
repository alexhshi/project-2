package org.example.exception;

/** Signals that the caller lacks permission for an operation so the API can return HTTP 403. */
public class ForbiddenException extends RuntimeException {
    public ForbiddenException(String message) {
        super(message);
    }
}
