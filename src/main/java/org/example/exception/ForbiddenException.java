package org.example.exception;

/** Maps permission failures to 403; invalid login credentials use UnauthorizedException instead. */
public class ForbiddenException extends RuntimeException {
    public ForbiddenException(String message) {
        super(message);
    }
}
