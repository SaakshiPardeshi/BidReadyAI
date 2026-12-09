package com.bidready.ai.document;

import com.bidready.ai.common.UnsafeUploadException;
import com.bidready.ai.config.StorageProperties;
import com.bidready.ai.document.processing.DevLoggingMalwareScanHook;
import com.bidready.ai.document.processing.FileSecurityValidator;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Unit tests verifying upload security: MIME magic bytes, path-traversal filename stripping,
 * extension allowlisting, and max size checks.
 */
class FileSecurityValidatorTest {

    private final FileSecurityValidator validator = createValidator(1024 * 1024);

    @Test
    void acceptsValidPdfAndSanitizesPathPrefix() {
        byte[] pdfBytes = "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n".getBytes(StandardCharsets.UTF_8);
        var result = validator.validate("../../secret/GST Certificate (2026).pdf", pdfBytes);

        assertEquals("application/pdf", result.detectedMimeType());
        assertEquals("GST_Certificate__2026_.pdf", result.sanitizedFilename());
    }

    @Test
    void rejectsSpoofedPdfContainingScriptOrHtml() {
        byte[] fakePdf = "<script>alert('xss')</script>".getBytes(StandardCharsets.UTF_8);
        assertThrows(UnsafeUploadException.class, () -> validator.validate("invoice.pdf", fakePdf));
    }

    @Test
    void rejectsExecutableBytesRenamedToPng() {
        byte[] peHeader = new byte[]{'M', 'Z', 0x00, 0x01, 0x02};
        assertThrows(UnsafeUploadException.class, () -> validator.validate("logo.png", peHeader));
    }

    @Test
    void rejectsDisallowedExtensionAndOversizedUpload() {
        FileSecurityValidator smallValidator = createValidator(10);
        byte[] pdfBytes = "%PDF-1.7\n1 0 obj\n".getBytes(StandardCharsets.UTF_8);
        assertThrows(UnsafeUploadException.class, () -> smallValidator.validate("big.pdf", pdfBytes));
        assertThrows(UnsafeUploadException.class, () -> validator.validate("payload.exe", pdfBytes));
    }

    private FileSecurityValidator createValidator(long maxSize) {
        StorageProperties props = new StorageProperties();
        props.setMaxFileSizeBytes(maxSize);
        return new FileSecurityValidator(props, new DevLoggingMalwareScanHook());
    }
}
