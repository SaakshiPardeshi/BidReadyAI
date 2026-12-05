package com.bidready.ai.common;

import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;

/**
 * Global REST exception handler converting domain and security exceptions into safe HTTP responses.
 */
@RestControllerAdvice(basePackages = "com.bidready.ai")
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleValidation(MethodArgumentNotValidException ex) {
        List<String> details = ex.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .toList();
        return ResponseEntity.badRequest().body(ApiResponse.error(
                HttpStatus.BAD_REQUEST.value(),
                "Validation failed",
                new ErrorResponse("VALIDATION_ERROR", "One or more input fields are invalid.", details)
        ));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleConstraintViolation(ConstraintViolationException ex) {
        return ResponseEntity.badRequest().body(ApiResponse.error(
                HttpStatus.BAD_REQUEST.value(),
                "Constraint violation",
                new ErrorResponse("CONSTRAINT_VIOLATION", ex.getMessage())
        ));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> handleUnreadableBody(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest().body(ApiResponse.error(
                HttpStatus.BAD_REQUEST.value(),
                "Invalid request payload",
                new ErrorResponse("INVALID_JSON", "Malformed JSON or incompatible field type.")
        ));
    }

    @ExceptionHandler(UnsafeUploadException.class)
    public ResponseEntity<ApiResponse<Void>> handleUnsafeUpload(UnsafeUploadException ex) {
        return ResponseEntity.badRequest().body(ApiResponse.error(
                HttpStatus.BAD_REQUEST.value(),
                ex.getMessage(),
                new ErrorResponse("UNSAFE_UPLOAD", ex.getMessage())
        ));
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotFound(ResourceNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiResponse.error(
                HttpStatus.NOT_FOUND.value(),
                ex.getMessage(),
                new ErrorResponse("NOT_FOUND", ex.getMessage())
        ));
    }

    @ExceptionHandler(BusinessConflictException.class)
    public ResponseEntity<ApiResponse<Void>> handleConflict(BusinessConflictException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiResponse.error(
                HttpStatus.CONFLICT.value(),
                ex.getMessage(),
                new ErrorResponse("CONFLICT", ex.getMessage())
        ));
    }

    @ExceptionHandler({BadCredentialsException.class, LockedException.class})
    public ResponseEntity<ApiResponse<Void>> handleAuthFailure(RuntimeException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiResponse.error(
                HttpStatus.UNAUTHORIZED.value(),
                ex.getMessage(),
                new ErrorResponse("AUTHENTICATION_FAILED", ex.getMessage())
        ));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDenied(AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error(
                HttpStatus.FORBIDDEN.value(),
                "Access denied",
                new ErrorResponse("ACCESS_DENIED", "You do not have permission to access this resource.")
        ));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception ex) {
        log.error("Unhandled REST exception", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiResponse.error(
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                "Internal server error",
                new ErrorResponse("INTERNAL_ERROR", "An unexpected error occurred. Please contact support.")
        ));
    }
}
