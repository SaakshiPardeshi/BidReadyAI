package com.bidready.ai.document;

import com.bidready.ai.common.UnsafeUploadException;
import com.bidready.ai.config.StorageProperties;
import com.bidready.ai.document.storage.SecureLocalVaultStorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Unit tests verifying SHA-256 checksum computation, roundtrip storage, and path-traversal blocking.
 */
class SecureVaultStorageTest {

    @TempDir
    Path tempDir;

    @Test
    void storesReadsAndVerifiesSha256() {
        StorageProperties props = new StorageProperties();
        props.setRootDir(tempDir.toString());
        SecureLocalVaultStorageService storage = new SecureLocalVaultStorageService(props);

        byte[] content = "%PDF-1.5\nSample Tender Content".getBytes(StandardCharsets.UTF_8);
        var stored = storage.store(UUID.randomUUID(), UUID.randomUUID(), 1, content);

        assertEquals(64, stored.sha256Hex().length());
        assertArrayEquals(content, storage.read(stored.storageKey()));
    }

    @Test
    void blocksPathTraversalKeys() {
        StorageProperties props = new StorageProperties();
        props.setRootDir(tempDir.toString());
        SecureLocalVaultStorageService storage = new SecureLocalVaultStorageService(props);

        assertThrows(UnsafeUploadException.class, () -> storage.resolveSafePath("../../etc/passwd"));
        assertThrows(UnsafeUploadException.class, () -> storage.read("../outside.bin"));
    }
}
