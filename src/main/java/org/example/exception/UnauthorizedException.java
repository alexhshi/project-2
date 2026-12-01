package org.example.exception;

/** Signals missing or invalid login credentials so the API can return HTTP 401. */
public class UnauthorizedException extends RuntimeException {
    public UnauthorizedException() {
        super("Valid banking user credentials are required.");
    }
}
