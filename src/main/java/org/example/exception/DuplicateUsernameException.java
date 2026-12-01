package org.example.exception;

/**
 * Distinguishes an existing username from ordinary invalid input so ApiExceptionHandler returns 409.
 * It extends ValidationException so existing validation catches still recognize this registration failure.
 */
public class DuplicateUsernameException extends ValidationException {
    public DuplicateUsernameException() {
        super("That username is already registered.");
    }
}
