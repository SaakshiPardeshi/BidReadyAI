package com.bidready.ai.document.processing;

import com.bidready.ai.document.domain.ExtractionMethod;

import java.util.List;

/**
 * Structured page-aware result produced by PDFBox + Tess4J extraction pipeline.
 */
public record DocumentTextExtractionResult(
        int pageCount,
        ExtractionMethod overallMethod,
        double averageConfidence,
        List<PageTextContent> pages,
        String combinedFormattedText
) {
    public record PageTextContent(
            int pageNumber,
            String text,
            ExtractionMethod method,
            double confidence
    ) {
    }
}
