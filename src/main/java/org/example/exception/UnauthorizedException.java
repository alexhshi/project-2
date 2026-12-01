package org.example.exception;

/** Maps unusable credentials to 401 with a Basic authentication challenge. */
public class UnauthorizedException extends RuntimeException {
    public UnauthorizedException() {
        super("Valid banking user credentials are required.");
    }
}
