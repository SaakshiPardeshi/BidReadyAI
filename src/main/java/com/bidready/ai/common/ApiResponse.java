package com.bidready.ai.common;

import java.time.Instant;

/**
 * Standardized REST API response envelope.
 */
public record ApiResponse<T>(
        Instant timestamp,
        int status,
        String message,
        T data,
        ErrorResponse error
) {
    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(Instant.now(), 200, "OK", data, null);
    }

    public static <T> ApiResponse<T> created(T data, String message) {
        return new ApiResponse<>(Instant.now(), 201, message, data, null);
    }

    public static <T> ApiResponse<T> error(int status, String message, ErrorResponse error) {
        return new ApiResponse<>(Instant.now(), status, message, null, error);
    }
}
