package org.example.exception;

/** Signals that user input or a requested banking operation violates an application rule. */
public class ValidationException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public ValidationException(String message) {
        super(message);
    }
}
