package com.bidready.ai.document.processing;

import com.bidready.ai.common.DocumentProcessingException;
import com.bidready.ai.config.OcrProperties;
import net.sourceforge.tess4j.ITesseract;
import net.sourceforge.tess4j.Tesseract;
import net.sourceforge.tess4j.TesseractException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;

/**
 * Thread-safe Tess4J OCR wrapper. Creates a fresh Tesseract instance per invocation
 * because JNA Tesseract handles are not safe across concurrent virtual threads.
 */
@Service
public class Tess4jOcrService {

    private final TessdataBootstrapService tessdataBootstrap;
    private final OcrProperties ocrProperties;

    public Tess4jOcrService(TessdataBootstrapService tessdataBootstrap, OcrProperties ocrProperties) {
        this.tessdataBootstrap = tessdataBootstrap;
        this.ocrProperties = ocrProperties;
    }

    public OcrPageOutput ocrPdfPage(PDDocument document, int zeroBasedPageIndex) {
        try {
            PDFRenderer renderer = new PDFRenderer(document);
            BufferedImage image = renderer.renderImageWithDPI(zeroBasedPageIndex, ocrProperties.getDpi(), ImageType.RGB);
            return runOcr(image);
        } catch (IOException ex) {
            throw new DocumentProcessingException("Failed to render PDF page " + (zeroBasedPageIndex + 1) + " for OCR", ex);
        }
    }

    public OcrPageOutput ocrImageBytes(byte[] imageBytes) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(imageBytes));
            if (image == null) {
                throw new DocumentProcessingException("Unable to decode image bytes for OCR.");
            }
            return runOcr(image);
        } catch (IOException ex) {
            throw new DocumentProcessingException("Failed to read image for OCR", ex);
        }
    }

    private OcrPageOutput runOcr(BufferedImage image) {
        ITesseract tesseract = new Tesseract();
        tesseract.setDatapath(tessdataBootstrap.getTessdataPath());
        tesseract.setLanguage("eng");
        tesseract.setPageSegMode(3); // Fully automatic page segmentation
        try {
            String raw = tesseract.doOCR(image);
            String cleaned = cleanText(raw);
            double confidence = estimateOcrConfidence(cleaned);
            return new OcrPageOutput(cleaned, confidence);
        } catch (TesseractException ex) {
            throw new DocumentProcessingException("Tesseract OCR execution failed", ex);
        }
    }

    public static String cleanText(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("\r\n", "\n")
                .replaceAll("[ \\t]+", " ")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
    }

    /**
     * Heuristic OCR quality estimator (0.00 to 0.95) based on alphanumeric word density
     * and absence of OCR symbol noise. Never reports 1.00 for OCR output.
     */
    public static double estimateOcrConfidence(String cleaned) {
        if (cleaned == null || cleaned.isBlank()) {
            return 0.0;
        }
        int totalNonSpace = 0;
        int alphaNum = 0;
        int noise = 0;
        for (int i = 0; i < cleaned.length(); i++) {
            char c = cleaned.charAt(i);
            if (Character.isWhitespace(c)) {
                continue;
            }
            totalNonSpace++;
            if (Character.isLetterOrDigit(c)) {
                alphaNum++;
            } else if (".,:-/%()&@#\"'".indexOf(c) < 0) {
                noise++;
            }
        }
        if (totalNonSpace == 0) {
            return 0.0;
        }
        double alphaRatio = (double) alphaNum / totalNonSpace;
        double noisePenalty = Math.min(0.45, ((double) noise / totalNonSpace) * 1.5);
        double lengthFactor = totalNonSpace < 15 ? 0.55 : 1.0;
        double score = Math.max(0.05, Math.min(0.95, (alphaRatio - noisePenalty) * lengthFactor));
        return Math.round(score * 10000.0) / 10000.0;
    }

    public record OcrPageOutput(String text, double confidence) {
    }
}
