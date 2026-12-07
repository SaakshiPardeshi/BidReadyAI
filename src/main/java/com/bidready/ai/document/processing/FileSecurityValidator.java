package com.bidready.ai.document.processing;

import com.bidready.ai.common.UnsafeUploadException;
import com.bidready.ai.config.StorageProperties;
import org.apache.tika.Tika;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;

/**
 * Defense-in-depth upload validator:
 * 1. Enforces non-empty and max file size.
 * 2. Strips path traversal segments & unsafe characters from filename.
 * 3. Validates allowlisted file extension.
 * 4. Inspects actual file magic bytes via Apache Tika (prevents renamed executables/scripts).
 * 5. Invokes MalwareScanHook SPI.
 */
@Component
public class FileSecurityValidator {

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("pdf", "png", "jpg", "jpeg");
    private static final Set<String> ALLOWED_MIME_TYPES = Set.of("application/pdf", "image/png", "image/jpeg");

    private final StorageProperties storageProperties;
    private final MalwareScanHook malwareScanHook;
    private final Tika tika = new Tika();

    public FileSecurityValidator(StorageProperties storageProperties, MalwareScanHook malwareScanHook) {
        this.storageProperties = storageProperties;
        this.malwareScanHook = malwareScanHook;
    }

    public ValidatedUpload validate(String rawFilename, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new UnsafeUploadException("Uploaded file cannot be empty.");
        }
        if (bytes.length > storageProperties.getMaxFileSizeBytes()) {
            throw new UnsafeUploadException("File exceeds maximum allowed size of "
                    + (storageProperties.getMaxFileSizeBytes() / (1024 * 1024)) + " MB.");
        }

        String sanitizedName = sanitizeFilename(rawFilename);
        String ext = extractExtension(sanitizedName);
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            throw new UnsafeUploadException("Unsupported file extension '." + ext + "'. Allowed: PDF, PNG, JPG, JPEG.");
        }

        String detectedMime = tika.detect(bytes, sanitizedName);
        if (!ALLOWED_MIME_TYPES.contains(detectedMime)) {
            throw new UnsafeUploadException("File content magic bytes detected as '" + detectedMime
                    + "', which is not permitted.");
        }
        if ("pdf".equals(ext) && !"application/pdf".equals(detectedMime)) {
            throw new UnsafeUploadException("File has .pdf extension but content is '" + detectedMime + "'.");
        }

        MalwareScanHook.ScanOutcome outcome = malwareScanHook.scan(bytes, detectedMime, sanitizedName);
        if (outcome.status() == MalwareScanHook.ScanStatus.QUARANTINED) {
            throw new UnsafeUploadException("File failed malware scan: " + outcome.details());
        }

        return new ValidatedUpload(sanitizedName, detectedMime, bytes.length);
    }

    public String sanitizeFilename(String rawFilename) {
        if (rawFilename == null || rawFilename.isBlank()) {
            throw new UnsafeUploadException("Filename is required.");
        }
        // Strip Windows or Unix directory prefixes
        String baseName = rawFilename.replace('\\', '/');
        int lastSlash = baseName.lastIndexOf('/');
        if (lastSlash >= 0) {
            baseName = baseName.substring(lastSlash + 1);
        }
        baseName = baseName.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (baseName.startsWith(".") || baseName.contains("..") || baseName.isBlank()) {
            throw new UnsafeUploadException("Invalid filename after sanitization.");
        }
        if (baseName.length() > 200) {
            baseName = baseName.substring(baseName.length() - 200);
        }
        return baseName;
    }

    private String extractExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot <= 0 || dot == filename.length() - 1) {
            throw new UnsafeUploadException("File must include a valid extension.");
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    public record ValidatedUpload(String sanitizedFilename, String detectedMimeType, long sizeBytes) {
    }
}
