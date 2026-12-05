package com.bidready.ai.common;

/**
 * Thrown when a business rule or uniqueness invariant prevents the requested operation.
 */
public class BusinessConflictException extends RuntimeException {
    public BusinessConflictException(String message) {
        super(message);
    }
}
