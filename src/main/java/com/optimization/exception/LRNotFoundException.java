package com.optimization.exception;

/**
 * Thrown when an LR number is not found in Elasticsearch.
 * Using a named exception instead of returning null:
 *  - null return values are easy to forget to check → NullPointerException
 *  - Named exceptions make the failure mode explicit and testable
 *  - Spring's @ExceptionHandler can intercept this and return HTTP 404
 */
public class LRNotFoundException extends RuntimeException {

    private final String lrNumber;

    public LRNotFoundException(String lrNumber) {
        super("LR number not found: " + lrNumber);
        this.lrNumber = lrNumber;
    }

    public String getLrNumber() {
        return lrNumber;
    }
}
