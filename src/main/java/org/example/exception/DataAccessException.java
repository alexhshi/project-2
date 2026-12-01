package org.example.exception;

/**
 * Retained for archived JDBC code. The REST handler sanitizes both this and Spring's persistence failures.
 */
public class DataAccessException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
