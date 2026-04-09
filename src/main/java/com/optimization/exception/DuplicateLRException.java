package com.optimization.exception;

/**
 * Thrown when a client tries to create an LR that already exists in PostgreSQL.
 * Maps to HTTP 409 Conflict.
 */
public class DuplicateLRException extends RuntimeException {

    private final Long lrNumber;

    public DuplicateLRException(Long lrNumber) {
        super("LR number already exists: " + lrNumber);
        this.lrNumber = lrNumber;
    }

    public Long getLrNumber() {
        return lrNumber;
    }
}
