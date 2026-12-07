package com.bidready.ai.document.processing;

import com.bidready.ai.common.DocumentProcessingException;
import com.bidready.ai.config.OcrProperties;
import com.bidready.ai.document.domain.ExtractionMethod;
import com.bidready.ai.document.processing.DocumentTextExtractionResult.PageTextContent;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Hybrid PDFBox + Tess4J document text extraction pipeline preserving page numbers
 * and tracking per-page extraction methods and confidence.
 */
@Service
public class PdfAndImageTextExtractor {

    private final Tess4jOcrService ocrService;
    private final OcrProperties ocrProperties;

    public PdfAndImageTextExtractor(Tess4jOcrService ocrService, OcrProperties ocrProperties) {
        this.ocrService = ocrService;
        this.ocrProperties = ocrProperties;
    }

    public DocumentTextExtractionResult extract(byte[] bytes, String mimeType) {
        if ("image/png".equals(mimeType) || "image/jpeg".equals(mimeType)) {
            var ocr = ocrService.ocrImageBytes(bytes);
            PageTextContent page = new PageTextContent(1, ocr.text(), ExtractionMethod.TESS4J_OCR, ocr.confidence());
            return new DocumentTextExtractionResult(
                    1,
                    ExtractionMethod.TESS4J_OCR,
                    ocr.confidence(),
                    List.of(page),
                    formatPages(List.of(page))
            );
        }

        if (!"application/pdf".equals(mimeType)) {
            throw new DocumentProcessingException("Unsupported MIME type for text extraction: " + mimeType);
        }

        try (PDDocument document = Loader.loadPDF(bytes)) {
            if (document.isEncrypted()) {
                throw new DocumentProcessingException("Encrypted/password-protected PDFs are not supported without unlocking.");
            }
            int totalPages = document.getNumberOfPages();
            if (totalPages <= 0) {
                throw new DocumentProcessingException("PDF contains zero pages.");
            }
            int pagesToRead = Math.min(totalPages, ocrProperties.getMaxPagesToProcess());

            List<PageTextContent> pages = new ArrayList<>(pagesToRead);
            int nativeCount = 0;
            int ocrCount = 0;
            double confidenceSum = 0.0;

            PDFTextStripper stripper = new PDFTextStripper();
            for (int pageNum = 1; pageNum <= pagesToRead; pageNum++) {
                stripper.setStartPage(pageNum);
                stripper.setEndPage(pageNum);
                String nativeText = Tess4jOcrService.cleanText(stripper.getText(document));

                PageTextContent content;
                if (countAlphaNum(nativeText) >= ocrProperties.getMinNativeCharsPerPage()) {
                    content = new PageTextContent(pageNum, nativeText, ExtractionMethod.PDFBOX_NATIVE, 1.0);
                    nativeCount++;
                } else {
                    var ocr = ocrService.ocrPdfPage(document, pageNum - 1);
                    String chosenText = !ocr.text().isBlank() ? ocr.text() : nativeText;
                    content = new PageTextContent(pageNum, chosenText, ExtractionMethod.TESS4J_OCR, ocr.confidence());
                    ocrCount++;
                }
                pages.add(content);
                confidenceSum += content.confidence();
            }

            ExtractionMethod overall = resolveOverallMethod(nativeCount, ocrCount);
            double avgConfidence = Math.round((confidenceSum / pages.size()) * 10000.0) / 10000.0;
            return new DocumentTextExtractionResult(totalPages, overall, avgConfidence, pages, formatPages(pages));
        } catch (DocumentProcessingException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new DocumentProcessingException("PDF appears corrupted or malformed: " + ex.getMessage(), ex);
        }
    }

    private ExtractionMethod resolveOverallMethod(int nativeCount, int ocrCount) {
        if (nativeCount > 0 && ocrCount > 0) {
            return ExtractionMethod.HYBRID;
        }
        return ocrCount > 0 ? ExtractionMethod.TESS4J_OCR : ExtractionMethod.PDFBOX_NATIVE;
    }

    private int countAlphaNum(String text) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (Character.isLetterOrDigit(text.charAt(i))) {
                count++;
            }
        }
        return count;
    }

    private String formatPages(List<PageTextContent> pages) {
        StringBuilder sb = new StringBuilder();
        for (PageTextContent page : pages) {
            if (!sb.isEmpty()) {
                sb.append("\n\n");
            }
            sb.append("[PAGE ").append(page.pageNumber()).append("]\n").append(page.text());
        }
        return sb.toString();
    }
}
