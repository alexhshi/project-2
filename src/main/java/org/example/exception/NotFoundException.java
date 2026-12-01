package org.example.exception;

/**
 * Maps to 404, including when a customer lookup targets staff, so staff records cannot be exposed.
 */
public class NotFoundException extends RuntimeException {
    public NotFoundException(String message) {
        super(message);
    }
}
