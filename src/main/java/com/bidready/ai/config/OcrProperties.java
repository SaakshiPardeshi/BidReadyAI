package com.bidready.ai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "bidready.ocr")
public class OcrProperties {

    private String tessdataPath = "C:/Program Files/Tesseract-OCR/tessdata";
    private float dpi = 300f;
    private int minNativeCharsPerPage = 40;
    private int maxPagesToProcess = 150;

    public String getTessdataPath() { return tessdataPath; }
    public void setTessdataPath(String tessdataPath) { this.tessdataPath = tessdataPath; }
    public float getDpi() { return dpi; }
    public void setDpi(float dpi) { this.dpi = dpi; }
    public int getMinNativeCharsPerPage() { return minNativeCharsPerPage; }
    public void setMinNativeCharsPerPage(int minNativeCharsPerPage) { this.minNativeCharsPerPage = minNativeCharsPerPage; }
    public int getMaxPagesToProcess() { return maxPagesToProcess; }
    public void setMaxPagesToProcess(int maxPagesToProcess) { this.maxPagesToProcess = maxPagesToProcess; }
}
