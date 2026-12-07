package com.bidready.ai.document.storage;

import com.bidready.ai.common.ResourceNotFoundException;
import com.bidready.ai.common.UnsafeUploadException;
import com.bidready.ai.config.StorageProperties;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Stores document binaries outside web roots under UUID-keyed paths with SHA-256 verification
 * and strict canonical path-traversal guards.
 */
@Service
public class SecureLocalVaultStorageService {

    private final Path vaultRoot;

    public SecureLocalVaultStorageService(StorageProperties storageProperties) {
        this.vaultRoot = Path.of(storageProperties.getRootDir()).toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.vaultRoot);
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to initialize secure vault root directory: " + this.vaultRoot, ex);
        }
    }

    public StoredArtifact store(UUID organizationId, UUID documentId, int versionNumber, byte[] bytes) {
        String storageKey = String.format("org_%s/doc_%s/v%d_%s.bin",
                organizationId, documentId, versionNumber, UUID.randomUUID());
        return writeArtifact(storageKey, bytes);
    }

    public StoredArtifact storeReport(UUID caseId, String extension, byte[] bytes) {
        String storageKey = String.format("reports/case_%s/rep_%s.%s",
                caseId, UUID.randomUUID(), extension);
        return writeArtifact(storageKey, bytes);
    }

    private StoredArtifact writeArtifact(String storageKey, byte[] bytes) {
        Path target = resolveSafePath(storageKey);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, bytes);
            String sha256 = computeSha256(bytes);
            return new StoredArtifact(storageKey, sha256, bytes.length);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to store artifact safely", ex);
        }
    }

    public byte[] read(String storageKey) {
        Path target = resolveSafePath(storageKey);
        if (!Files.exists(target) || !Files.isRegularFile(target)) {
            throw new ResourceNotFoundException("Stored document binary not found.");
        }
        try {
            return Files.readAllBytes(target);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read document artifact", ex);
        }
    }

    public Path resolveSafePath(String storageKey) {
        if (storageKey == null || storageKey.isBlank() || storageKey.contains("..")) {
            throw new UnsafeUploadException("Rejected unsafe storage key path.");
        }
        Path resolved = vaultRoot.resolve(storageKey).normalize();
        if (!resolved.startsWith(vaultRoot)) {
            throw new UnsafeUploadException("Path traversal attempt blocked.");
        }
        return resolved;
    }

    public String computeSha256(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    public record StoredArtifact(String storageKey, String sha256Hex, long sizeBytes) {
    }
}
