package com.bidready.ai.verification.crossdoc;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic normalization utilities for Indian procurement identifiers, legal names,
 * financial years, and INR monetary amounts.
 */
@Component
public class FieldNormalizer {

    private static final Pattern GSTIN_REGEX = Pattern.compile("^[0-9]{2}([A-Z]{5}[0-9]{4}[A-Z])[1-9A-Z]Z[0-9A-Z]$");
    private static final Pattern FY_SHORT_REGEX = Pattern.compile("^(?:FY\\s*)?(20\\d{2})\\s*[-/]\\s*(\\d{2}|20\\d{2})$", Pattern.CASE_INSENSITIVE);

    public String normalizeCompanyName(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String norm = raw.toUpperCase(Locale.ROOT)
                .replace("&", " AND ")
                .replaceAll("[^A-Z0-9\\s]", " ")
                .replaceAll("\\bPVT\\b", "PRIVATE")
                .replaceAll("\\bLTD\\b", "LIMITED")
                .replaceAll("\\bCO\\b", "COMPANY")
                .replaceAll("\\bM/S\\b", "")
                .replaceAll("\\bMS\\b", "")
                .replaceAll("\\s+", " ")
                .trim();
        return norm;
    }

    public String normalizeIdentifier(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        return raw.replaceAll("[\\s-]+", "").toUpperCase(Locale.ROOT).trim();
    }

    public String normalizeAddress(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        return raw.toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9\\s]", " ")
                .replaceAll("\\bRD\\b", "ROAD")
                .replaceAll("\\bST\\b", "STREET")
                .replaceAll("\\bNO\\b", "NUMBER")
                .replaceAll("\\s+", " ")
                .trim();
    }

    public Optional<String> extractPanFromGstin(String gstinRaw) {
        String norm = normalizeIdentifier(gstinRaw);
        Matcher m = GSTIN_REGEX.matcher(norm);
        return m.matches() ? Optional.of(m.group(1)) : Optional.empty();
    }

    public String normalizeFinancialYear(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        Matcher m = FY_SHORT_REGEX.matcher(raw.trim());
        if (m.matches()) {
            String start = m.group(1);
            String end = m.group(2);
            if (end.length() == 2) {
                end = start.substring(0, 2) + end;
            }
            return start + "-" + end;
        }
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    public Optional<BigDecimal> parseInrAmount(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        try {
            String cleaned = raw.replaceAll("(?i)(inr|rs\\.?|₹|,|\\s)", "");
            return Optional.of(new BigDecimal(cleaned));
        } catch (NumberFormatException ex) {
            return Optional.empty();
        }
    }

    public double jaccardTokenSimilarity(String normalizedA, String normalizedB) {
        if (normalizedA.isBlank() || normalizedB.isBlank()) {
            return 0.0;
        }
        Set<String> tokensA = new HashSet<>(Arrays.asList(normalizedA.split("\\s+")));
        Set<String> tokensB = new HashSet<>(Arrays.asList(normalizedB.split("\\s+")));
        Set<String> intersection = new HashSet<>(tokensA);
        intersection.retainAll(tokensB);
        Set<String> union = new HashSet<>(tokensA);
        union.addAll(tokensB);
        return union.isEmpty() ? 0.0 : (double) intersection.size() / union.size();
    }
}
