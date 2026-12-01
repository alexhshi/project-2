package org.example.exception;

/** Signals that registration tried to use an existing username so the API can return HTTP 409. */
public class DuplicateUsernameException extends ValidationException {
    public DuplicateUsernameException() {
        super("That username is already registered.");
    }
}
