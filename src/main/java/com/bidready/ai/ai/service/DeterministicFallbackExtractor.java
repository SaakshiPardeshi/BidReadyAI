package com.bidready.ai.ai.service;

import com.bidready.ai.ai.dto.AiExtractionDtos.AiDocumentExtractionResponse;
import com.bidready.ai.ai.dto.AiExtractionDtos.AiExtractedFieldItem;
import com.bidready.ai.ai.dto.AiExtractionDtos.AiExtractedRequirementItem;
import com.bidready.ai.ai.dto.AiExtractionDtos.AiTenderAnalysisResponse;
import com.bidready.ai.tender.domain.RequirementCategory;
import com.bidready.ai.tender.domain.RequirementCriticality;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic regex & clause-heuristic extractor used when no live LLM API key is configured
 * (e.g., offline testing, CI pipelines, or fallback when external LLM is unreachable).
 * Always grounds every extracted item directly in [PAGE N] source text.
 */
@Component
public class DeterministicFallbackExtractor {

    private static final Pattern PAGE_BLOCK = Pattern.compile("\\[PAGE (\\d+)\\]\\s*([\\s\\S]*?)(?=\\[PAGE \\d+\\]|$)");
    private static final Pattern PAN_PATTERN = Pattern.compile("\\b([A-Z]{5}[0-9]{4}[A-Z])\\b");
    private static final Pattern GSTIN_PATTERN = Pattern.compile("\\b([0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z])\\b");
    private static final Pattern UDYAM_PATTERN = Pattern.compile("\\b(UDYAM-[A-Z]{2}-\\d{2}-\\d{7})\\b");
    private static final Pattern FY_PATTERN = Pattern.compile("\\b((?:20\\d{2})-(?:20\\d{2}|\\d{2}))\\b");
    private static final Pattern ISO_DATE_PATTERN = Pattern.compile("\\b(20\\d{2}-\\d{2}-\\d{2})\\b");
    private static final Pattern TURNOVER_CR_PATTERN = Pattern.compile("(?i)(?:turnover|annual\\s+turnover)[^\\d]{0,40}(\\d+(?:\\.\\d+)?)\\s*(?:cr|crore|crores)");
    private static final Pattern TURNOVER_INR_PATTERN = Pattern.compile("(?i)(?:turnover|annual\\s+turnover)[^\\d]{0,40}(?:inr|rs\\.?|₹)\\s*([0-9,]+(?:\\.\\d+)?)");
    private static final Pattern LOCAL_CONTENT_PATTERN = Pattern.compile("(?i)local\\s+content[^\\d]{0,30}(\\d+(?:\\.\\d+)?)\\s*%");
    private static final Pattern EXP_YEARS_PATTERN = Pattern.compile("(?i)(\\d+)\\s+years?\\s+(?:of\\s+)?(?:similar\\s+)?experience");

    public AiTenderAnalysisResponse extractTenderRequirements(String pageTaggedText) {
        List<AiExtractedRequirementItem> items = new ArrayList<>();
        if (pageTaggedText == null || pageTaggedText.isBlank()) {
            return new AiTenderAnalysisResponse(items, List.of("Empty tender text"));
        }

        Matcher pageMatcher = PAGE_BLOCK.matcher(pageTaggedText);
        int seq = 1;
        boolean foundPages = false;
        while (pageMatcher.find()) {
            foundPages = true;
            int pageNum = Integer.parseInt(pageMatcher.group(1));
            String pageBody = pageMatcher.group(2);
            seq = scanLinesForRequirements(pageBody, pageNum, items, seq);
        }
        if (!foundPages) {
            scanLinesForRequirements(pageTaggedText, 1, items, seq);
        }
        return new AiTenderAnalysisResponse(items, List.of("Extracted using deterministic clause-pattern fallback (no live AI API key configured)."));
    }

    private int scanLinesForRequirements(String text, int pageNum, List<AiExtractedRequirementItem> items, int seq) {
        String[] lines = text.split("\\r?\\n");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.length() < 15) {
                continue;
            }
            String lower = line.toLowerCase(Locale.ROOT);
            if (lower.contains("gst") && (lower.contains("registration") || lower.contains("gstin") || lower.contains("active"))) {
                items.add(req("REQ-STAT-" + seq++, "Active GST Registration", line, pageNum,
                        RequirementCategory.STATUTORY, RequirementCriticality.CRITICAL_MANDATORY,
                        "RULE_DOC_PRESENCE", null, null, "GST_CERT"));
            } else if (lower.contains("udyam") || lower.contains("msme")) {
                items.add(req("REQ-STAT-" + seq++, "Udyam / MSME Registration", line, pageNum,
                        RequirementCategory.STATUTORY, RequirementCriticality.MANDATORY,
                        "RULE_DOC_PRESENCE", null, null, "UDYAM_CERT"));
            } else if (lower.contains("pan") && (lower.contains("card") || lower.contains("income tax") || lower.contains("valid pan"))) {
                items.add(req("REQ-STAT-" + seq++, "Valid PAN Card", line, pageNum,
                        RequirementCategory.STATUTORY, RequirementCriticality.CRITICAL_MANDATORY,
                        "RULE_STATUTORY_ID_FORMAT", null, null, "PAN_CARD"));
            } else if (lower.contains("turnover")) {
                BigDecimal threshold = parseTurnoverThreshold(line);
                items.add(req("REQ-FIN-" + seq++, "Minimum Annual Turnover", line, pageNum,
                        RequirementCategory.FINANCIAL, RequirementCriticality.CRITICAL_MANDATORY,
                        "RULE_TURNOVER_THRESHOLD", threshold, threshold != null ? "INR" : null, "TURNOVER_CERT"));
            } else if (lower.contains("experience") || lower.contains("work order")) {
                BigDecimal yrs = extractFirstGroupNumber(EXP_YEARS_PATTERN, line);
                items.add(req("REQ-EXP-" + seq++, "Prior Experience / Work Orders", line, pageNum,
                        RequirementCategory.EXPERIENCE, RequirementCriticality.MANDATORY,
                        "RULE_EXPERIENCE_WORK_ORDER", yrs, yrs != null ? "YEARS" : null, "WORK_ORDER"));
            } else if (lower.contains("oem") && lower.contains("authori")) {
                items.add(req("REQ-OEM-" + seq++, "OEM Authorization Certificate", line, pageNum,
                        RequirementCategory.OEM_AUTHORIZATION, RequirementCriticality.CRITICAL_MANDATORY,
                        "RULE_OEM_AUTHORIZATION", null, null, "OEM_AUTH"));
            } else if (lower.contains("local content") || lower.contains("make in india")) {
                BigDecimal pct = extractFirstGroupNumber(LOCAL_CONTENT_PATTERN, line);
                items.add(req("REQ-MII-" + seq++, "Make in India Local Content", line, pageNum,
                        RequirementCategory.LOCAL_CONTENT, RequirementCriticality.MANDATORY,
                        "RULE_MII_LOCAL_CONTENT", pct, pct != null ? "PCT" : null, "MII_DECLARATION"));
            } else if (lower.contains("iso") || lower.contains("bis")) {
                items.add(req("REQ-TECH-" + seq++, "Technical / Quality Certification (ISO/BIS)", line, pageNum,
                        RequirementCategory.TECHNICAL, RequirementCriticality.MANDATORY,
                        "RULE_EXPIRY_FRESHNESS", null, null, lower.contains("bis") ? "BIS_CERT" : "ISO_CERT"));
            } else if (lower.contains("blacklist") || lower.contains("debar")) {
                items.add(req("REQ-DECL-" + seq++, "Non-Blacklisting Declaration", line, pageNum,
                        RequirementCategory.DECLARATION, RequirementCriticality.CRITICAL_MANDATORY,
                        "RULE_DOC_PRESENCE", null, null, "NON_BLACKLISTING_DECL"));
            }
        }
        return seq;
    }

    public AiDocumentExtractionResponse extractDocumentFields(String pageTaggedText) {
        List<AiExtractedFieldItem> fields = new ArrayList<>();
        if (pageTaggedText == null || pageTaggedText.isBlank()) {
            return new AiDocumentExtractionResponse(fields, List.of("Empty document text"));
        }
        Matcher pageMatcher = PAGE_BLOCK.matcher(pageTaggedText);
        boolean foundPages = false;
        while (pageMatcher.find()) {
            foundPages = true;
            int pageNum = Integer.parseInt(pageMatcher.group(1));
            scanTextForFields(pageMatcher.group(2), pageNum, fields);
        }
        if (!foundPages) {
            scanTextForFields(pageTaggedText, 1, fields);
        }
        return new AiDocumentExtractionResponse(fields, List.of());
    }

    private void scanTextForFields(String text, int pageNum, List<AiExtractedFieldItem> fields) {
        Matcher gstin = GSTIN_PATTERN.matcher(text);
        if (gstin.find()) {
            fields.add(new AiExtractedFieldItem("GSTIN", gstin.group(1), gstin.group(1), pageNum, gstin.group(1), 0.92));
        }
        Matcher pan = PAN_PATTERN.matcher(text);
        if (pan.find()) {
            fields.add(new AiExtractedFieldItem("PAN", pan.group(1), pan.group(1), pageNum, pan.group(1), 0.92));
        }
        Matcher udyam = UDYAM_PATTERN.matcher(text);
        if (udyam.find()) {
            fields.add(new AiExtractedFieldItem("UDYAM_NUMBER", udyam.group(1), udyam.group(1), pageNum, udyam.group(1), 0.92));
        }
        Matcher fy = FY_PATTERN.matcher(text);
        if (fy.find()) {
            fields.add(new AiExtractedFieldItem("FINANCIAL_YEAR", fy.group(1), fy.group(1), pageNum, fy.group(1), 0.85));
        }
        BigDecimal turnover = parseTurnoverThreshold(text);
        if (turnover != null) {
            String raw = turnover.toPlainString();
            fields.add(new AiExtractedFieldItem("ANNUAL_TURNOVER_INR", raw, raw, pageNum, text.substring(0, Math.min(text.length(), 120)), 0.82));
        }
        BigDecimal localPct = extractFirstGroupNumber(LOCAL_CONTENT_PATTERN, text);
        if (localPct != null) {
            fields.add(new AiExtractedFieldItem("LOCAL_CONTENT_PCT", localPct.toPlainString(), localPct.toPlainString(), pageNum, "local content " + localPct + "%", 0.85));
        }
        Matcher expiry = Pattern.compile("(?i)expir(?:y|es|ing)\\s*(?:date)?\\s*[:\\-]?\\s*(20\\d{2}-\\d{2}-\\d{2})").matcher(text);
        if (expiry.find()) {
            fields.add(new AiExtractedFieldItem("EXPIRY_DATE", expiry.group(1), expiry.group(1), pageNum, expiry.group(0), 0.88));
        } else {
            Matcher anyDate = ISO_DATE_PATTERN.matcher(text);
            if (anyDate.find()) {
                fields.add(new AiExtractedFieldItem("DOCUMENT_DATE", anyDate.group(1), anyDate.group(1), pageNum, anyDate.group(1), 0.70));
            }
        }
        Matcher company = Pattern.compile("(?i)(?:legal\\s+name|company\\s+name|m/s\\.?)\\s*[:\\-]?\\s*([A-Za-z0-9&.,\\s]{4,80}(?:Pvt\\.?\\s*Ltd\\.?|Private\\s+Limited|Limited|LLP))").matcher(text);
        if (company.find()) {
            String name = company.group(1).trim();
            fields.add(new AiExtractedFieldItem("COMPANY_NAME", name, name.toUpperCase(Locale.ROOT), pageNum, company.group(0), 0.85));
        }
    }

    private BigDecimal parseTurnoverThreshold(String line) {
        Matcher cr = TURNOVER_CR_PATTERN.matcher(line);
        if (cr.find()) {
            return new BigDecimal(cr.group(1)).multiply(BigDecimal.valueOf(10_000_000L));
        }
        Matcher inr = TURNOVER_INR_PATTERN.matcher(line);
        if (inr.find()) {
            return new BigDecimal(inr.group(1).replace(",", ""));
        }
        return null;
    }

    private BigDecimal extractFirstGroupNumber(Pattern p, String line) {
        Matcher m = p.matcher(line);
        return m.find() ? new BigDecimal(m.group(1)) : null;
    }

    private AiExtractedRequirementItem req(
            String code, String title, String clause, int page,
            RequirementCategory category, RequirementCriticality criticality,
            String ruleCode, BigDecimal threshold, String unit, String docType) {
        return new AiExtractedRequirementItem(
                code, title, clause, clause, "Page " + page, page,
                category, criticality, ruleCode, threshold, unit, docType, "ALL", 0.82);
    }
}
