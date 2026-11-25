package org.example.exception;

/** Wraps database failures from the inherited JDBC repositories for the service and controller layers. */
public class DataAccessException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
