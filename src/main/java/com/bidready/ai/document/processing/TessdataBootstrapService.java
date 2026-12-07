package com.bidready.ai.document.processing;

import com.bidready.ai.config.OcrProperties;
import com.bidready.ai.config.StorageProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Resolves tessdata directory, falling back to extracting bundled Tess4J traineddata
 * from the classpath if a system Tesseract tessdata folder is absent.
 */
@Component
public class TessdataBootstrapService {

    private static final Logger log = LoggerFactory.getLogger(TessdataBootstrapService.class);

    private final Path resolvedTessdataDir;

    public TessdataBootstrapService(OcrProperties ocrProperties, StorageProperties storageProperties) {
        Path configured = Path.of(ocrProperties.getTessdataPath()).toAbsolutePath().normalize();
        if (Files.exists(configured.resolve("eng.traineddata"))) {
            this.resolvedTessdataDir = configured;
            log.info("Using configured Tesseract tessdata directory: {}", configured);
            return;
        }

        Path fallbackDir = Path.of(storageProperties.getRootDir(), ".tessdata").toAbsolutePath().normalize();
        try {
            Files.createDirectories(fallbackDir);
            copyIfPresent("tessdata/eng.traineddata", fallbackDir.resolve("eng.traineddata"));
            copyIfPresent("tessdata/osd.traineddata", fallbackDir.resolve("osd.traineddata"));
            this.resolvedTessdataDir = fallbackDir;
            log.info("Initialized bundled Tess4J tessdata directory at {}", fallbackDir);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to initialize Tess4J tessdata directory", ex);
        }
    }

    public String getTessdataPath() {
        return resolvedTessdataDir.toString();
    }

    private void copyIfPresent(String resourcePath, Path target) throws IOException {
        if (Files.exists(target)) {
            return;
        }
        ClassPathResource res = new ClassPathResource(resourcePath);
        if (res.exists()) {
            try (InputStream in = res.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }
}
