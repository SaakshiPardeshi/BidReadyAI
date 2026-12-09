package com.bidready.ai.document;

import com.bidready.ai.auth.domain.Organization;
import com.bidready.ai.auth.domain.OrganizationType;
import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.domain.User;
import com.bidready.ai.auth.repository.OrganizationRepository;
import com.bidready.ai.auth.repository.RoleRepository;
import com.bidready.ai.auth.repository.UserRepository;
import com.bidready.ai.common.DocumentProcessingException;
import com.bidready.ai.document.domain.ExtractionMethod;
import com.bidready.ai.document.domain.OwnerScope;
import com.bidready.ai.document.domain.ProcessingStatus;
import com.bidready.ai.document.processing.PdfAndImageTextExtractor;
import com.bidready.ai.document.service.DocumentProcessingService;
import com.bidready.ai.document.service.DocumentService;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Milestone 7 integration tests covering:
 * 1. Native multi-page PDFBox extraction with [PAGE N] preservation
 * 2. Scanned image-only PDF triggering Tess4J OCR fallback
 * 3. Hybrid PDF (page 1 native + page 2 scanned)
 * 4. Blank/low-quality scanned page low confidence handling
 * 5. Corrupted PDF graceful marking as CORRUPTED_OR_UNREADABLE
 */
@SpringBootTest
class PdfAndOcrExtractionTest {

    @Autowired private PdfAndImageTextExtractor extractor;
    @Autowired private DocumentService documentService;
    @Autowired private DocumentProcessingService processingService;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @Test
    void extractsNativeMultiPagePdfWithPageMarkers() throws Exception {
        byte[] pdf = buildNativePdf(
                "Tender Clause 4.1: Minimum average annual turnover INR 25000000 required across last three FYs.",
                "Page Two Declaration: Bidder must submit active GSTIN 27AABCU9603R1ZM and valid Udyam certificate.");

        var result = extractor.extract(pdf, "application/pdf");

        assertEquals(2, result.pageCount());
        assertEquals(ExtractionMethod.PDFBOX_NATIVE, result.overallMethod());
        assertEquals(1.0, result.averageConfidence());
        assertTrue(result.combinedFormattedText().contains("[PAGE 1]"));
        assertTrue(result.combinedFormattedText().contains("[PAGE 2]"));
        assertTrue(result.combinedFormattedText().contains("27AABCU9603R1ZM"));
    }

    @Test
    void extractsScannedImageOnlyPdfUsingTess4jOcr() throws Exception {
        byte[] scannedPdf = buildScannedImagePdf("GSTIN 27AABCU9603R1ZM UDYAM TURNOVER VERIFIED");

        var result = extractor.extract(scannedPdf, "application/pdf");

        assertEquals(1, result.pageCount());
        assertEquals(ExtractionMethod.TESS4J_OCR, result.overallMethod());
        assertTrue(result.averageConfidence() > 0.3, "Expected readable OCR confidence, got " + result.averageConfidence());
        String upper = result.combinedFormattedText().toUpperCase();
        assertTrue(upper.contains("GSTIN") || upper.contains("UDYAM") || upper.contains("TURNOVER"),
                "Expected OCR text to contain rendered keywords, got: " + upper);
    }

    @Test
    void extractsHybridNativeAndScannedPdf() throws Exception {
        byte[] hybridPdf = buildHybridPdf(
                "Clause 1.1: Active PAN and GST Registration Certificate must be uploaded in cover one.",
                "UDYAM MSME CERTIFICATE NUMBER 2026");

        var result = extractor.extract(hybridPdf, "application/pdf");

        assertEquals(2, result.pageCount());
        assertEquals(ExtractionMethod.HYBRID, result.overallMethod());
    }

    @Test
    void handlesBlankScanWithLowConfidenceAndCorruptedPdfSafely() throws Exception {
        // Blank white image embedded in PDF -> OCR returns empty -> confidence 0.0
        BufferedImage blank = new BufferedImage(600, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = blank.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 600, 200);
        g.dispose();

        byte[] blankPdf;
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            PDImageXObject img = LosslessFactory.createFromImage(doc, blank);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.drawImage(img, 50, 500, 300, 100);
            }
            doc.save(baos);
            blankPdf = baos.toByteArray();
        }
        var blankResult = extractor.extract(blankPdf, "application/pdf");
        assertEquals(ExtractionMethod.TESS4J_OCR, blankResult.overallMethod());
        assertEquals(0.0, blankResult.averageConfidence());

        // Corrupted PDF directly throws DocumentProcessingException
        byte[] corrupted = "%PDF-1.7\nCORRUPTED_BINARY_STREAM_WITHOUT_TRAILER".getBytes(StandardCharsets.UTF_8);
        assertThrows(DocumentProcessingException.class, () -> extractor.extract(corrupted, "application/pdf"));

        // DocumentProcessingService persists CORRUPTED_OR_UNREADABLE without throwing
        authenticateTempBidder();
        try {
            var uploaded = documentService.uploadNewDocument(
                    "OTHER", "Corrupted Scan", OwnerScope.BIDDER_VAULT,
                    "broken.pdf", corrupted, null, null, null);
            var textResult = processingService.extractForDocument(uploaded.id(), 1);
            assertEquals(ProcessingStatus.CORRUPTED_OR_UNREADABLE, textResult.processingStatus());
            assertEquals(ExtractionMethod.FAILED, textResult.extractionMethod());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void authenticateTempBidder() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Organization org = organizationRepository.save(
                new Organization("OCR Org " + suffix, OrganizationType.BIDDER_ORG, "OCR-" + suffix));
        User user = userRepository.save(new User(
                org, "ocr-" + suffix + "@test.local", "OCR Tester",
                passwordEncoder.encode("Pass@12345"),
                Set.of(roleRepository.findByName(RoleName.BIDDER).orElseThrow())));
        var principal = BidReadyUserPrincipal.fromEntity(user);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    private byte[] buildNativePdf(String page1Text, String page2Text) throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            addNativePage(doc, page1Text);
            addNativePage(doc, page2Text);
            doc.save(baos);
            return baos.toByteArray();
        }
    }

    private byte[] buildScannedImagePdf(String textToRender) throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            addScannedPage(doc, textToRender);
            doc.save(baos);
            return baos.toByteArray();
        }
    }

    private byte[] buildHybridPdf(String page1Native, String page2Scanned) throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            addNativePage(doc, page1Native);
            addScannedPage(doc, page2Scanned);
            doc.save(baos);
            return baos.toByteArray();
        }
    }

    private void addNativePage(PDDocument doc, String text) throws Exception {
        PDPage page = new PDPage();
        doc.addPage(page);
        try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
            cs.beginText();
            cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
            cs.newLineAtOffset(50, 700);
            cs.showText(text);
            cs.endText();
        }
    }

    private void addScannedPage(PDDocument doc, String text) throws Exception {
        BufferedImage img = new BufferedImage(1400, 300, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        g.setColor(Color.BLACK);
        g.setFont(new Font("SansSerif", Font.BOLD, 42));
        g.drawString(text, 40, 160);
        g.dispose();

        PDPage page = new PDPage();
        doc.addPage(page);
        PDImageXObject pdImg = LosslessFactory.createFromImage(doc, img);
        try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
            cs.drawImage(pdImg, 30, 500, 520, 115);
        }
    }
}
