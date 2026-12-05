package com.bidready.ai.common;

/**
 * Thrown when PDF parsing or OCR fails due to corrupted, encrypted, or unreadable content.
 */
public class DocumentProcessingException extends RuntimeException {
    public DocumentProcessingException(String message, Throwable cause) {
        super(message, cause);
    }

    public DocumentProcessingException(String message) {
        super(message);
    }
}
