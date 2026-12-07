package com.bidready.ai.document.domain;

public enum ExtractionMethod {
    PDFBOX_NATIVE,
    TESS4J_OCR,
    HYBRID,
    FAILED,
    PENDING
}
