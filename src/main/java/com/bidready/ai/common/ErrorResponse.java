package com.bidready.ai.common;

import java.util.List;

/**
 * Standardized error detail payload without leaking internal stack traces or SQL details.
 */
public record ErrorResponse(
        String code,
        String message,
        List<String> details
) {
    public ErrorResponse(String code, String message) {
        this(code, message, List.of());
    }
}
