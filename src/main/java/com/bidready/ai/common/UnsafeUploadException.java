package com.bidready.ai.common;

/**
 * Thrown when an uploaded file fails size, extension, MIME magic-byte, filename, or malware validation.
 */
public class UnsafeUploadException extends RuntimeException {
    public UnsafeUploadException(String message) {
        super(message);
    }
}
