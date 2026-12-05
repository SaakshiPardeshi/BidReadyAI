package com.bidready.ai.common;

/**
 * Thrown when a requested entity does not exist or is outside accessible scope.
 */
public class ResourceNotFoundException extends RuntimeException {
    public ResourceNotFoundException(String message) {
        super(message);
    }
}
