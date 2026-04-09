package com.optimization.exception;

import com.optimization.dto.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.stream.Collectors;

/**
 * Centralised error handling — maps exceptions to HTTP responses.
 *
 * FIX: Without this, duplicate LR numbers produce a 500 with a cryptic
 * Hibernate ConstraintViolationException stack trace. With this, clients
 * get a clean 409 Conflict with a helpful message.
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    @ExceptionHandler(LRNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotFound(LRNotFoundException ex) {
        log.warn("LR not found: {}", ex.getLrNumber());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error(ex.getMessage()));
    }

    @ExceptionHandler(DuplicateLRException.class)
    public ResponseEntity<ApiResponse<Void>> handleDuplicate(DuplicateLRException ex) {
        log.warn("Duplicate LR attempt: {}", ex.getLrNumber());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.error(ex.getMessage()));
    }

    /**
     * Catches DB-level constraint violations (e.g., unique key violation on lrNumber).
     * This is a safety net in case DuplicateLRException is not thrown upstream.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleDbConstraint(DataIntegrityViolationException ex) {
        log.error("DB constraint violation: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.error("Record already exists or violates a database constraint"));
    }

    /**
     * Catches @Valid failures on request bodies.
     * Returns all validation errors in one response.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleValidation(MethodArgumentNotValidException ex) {
        String errors = ex.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .collect(Collectors.joining(", "));
        log.warn("Validation failed: {}", errors);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error("Validation failed: " + errors));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleGeneric(Exception ex) {
        log.error("Unexpected error: {}", ex.getMessage(), ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error("An unexpected error occurred"));
    }

    @ExceptionHandler(CsvImportException.class)
    public ResponseEntity<ApiResponse<Void>> handleCsvImport(CsvImportException ex) {
        log.warn("CSV import failed: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error(ex.getMessage()));
    }
}
