package com.bidready.ai.compliance.engine;

import com.bidready.ai.common.VerificationLabel;
import com.bidready.ai.compliance.domain.ComplianceStatus;
import com.bidready.ai.document.domain.DocumentVersion;
import com.bidready.ai.document.domain.ExtractionMethod;
import com.bidready.ai.document.domain.FieldVerificationStatus;
import com.bidready.ai.document.domain.ProcessingStatus;
import com.bidready.ai.tender.domain.RequirementReviewStatus;
import com.bidready.ai.tender.domain.TenderRequirement;
import com.bidready.ai.verification.domain.CaseDocument;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Separates overall confidence into 6 transparent dimensions instead of one misleading score.
 */
@Component
public class ConfidenceBreakdownCalculator {

    public Map<String, Object> calculate(
            TenderRequirement req,
            List<CaseDocument> matchedDocs,
            RuleEvaluationOutcome outcome) {

        double aiExtraction = req.getExtractionConfidence() != null
                ? req.getExtractionConfidence().doubleValue()
                : 1.0;

        double ocrQuality = computeOcrConfidence(matchedDocs);
        double evidenceCompleteness = computeEvidenceCompleteness(matchedDocs, outcome.status());
        double sourceReliability = computeSourceReliability(outcome.verificationLabel(), matchedDocs);
        double ruleCertainty = switch (outcome.status()) {
            case VERIFIED_COMPLIANT, VERIFIED_NON_COMPLIANT, NOT_APPLICABLE -> 1.0;
            case MISSING_EVIDENCE -> 0.90;
            case PARTIALLY_COMPLIANT -> 0.70;
            case NEEDS_MANUAL_REVIEW, UNVERIFIABLE, VERIFICATION_PENDING -> 0.40;
        };

        double verificationCertainty = round4(Math.min(
                Math.min(ocrQuality, evidenceCompleteness > 0 ? evidenceCompleteness : 0.25),
                Math.min(sourceReliability, ruleCertainty)));

        boolean reviewRecommended = outcome.requiresHumanReview()
                || req.getReviewStatus() == RequirementReviewStatus.PENDING_REVIEW
                || ocrQuality < 0.65
                || verificationCertainty < 0.60;

        Map<String, Object> breakdown = new LinkedHashMap<>();
        breakdown.put("aiExtractionConfidence", round4(aiExtraction));
        breakdown.put("ocrQualityConfidence", round4(ocrQuality));
        breakdown.put("evidenceCompleteness", round4(evidenceCompleteness));
        breakdown.put("sourceReliability", round4(sourceReliability));
        breakdown.put("ruleCertainty", round4(ruleCertainty));
        breakdown.put("verificationCertainty", verificationCertainty);
        breakdown.put("reviewRecommended", reviewRecommended);
        breakdown.put("explanation", reviewRecommended
                ? "Human review recommended due to pending requirement review, low OCR quality, or unverified source."
                : "Deterministic rule satisfied with complete supporting evidence.");
        return breakdown;
    }

    private double computeOcrConfidence(List<CaseDocument> docs) {
        if (docs.isEmpty()) {
            return 0.0;
        }
        return docs.stream()
                .map(CaseDocument::getDocumentVersion)
                .mapToDouble(dv -> {
                    if (dv.getProcessingStatus() == ProcessingStatus.CORRUPTED_OR_UNREADABLE) {
                        return 0.0;
                    }
                    if (dv.getExtractionMethod() == ExtractionMethod.PDFBOX_NATIVE) {
                        return 1.0;
                    }
                    return dv.getOcrConfidence() != null ? dv.getOcrConfidence().doubleValue() : 0.75;
                })
                .average()
                .orElse(0.75);
    }

    private double computeEvidenceCompleteness(List<CaseDocument> docs, ComplianceStatus status) {
        if (status == ComplianceStatus.MISSING_EVIDENCE) {
            return 0.0;
        }
        if (docs.isEmpty()) {
            return status == ComplianceStatus.VERIFIED_COMPLIANT ? 0.85 : 0.25;
        }
        boolean anyUnextracted = docs.stream()
                .anyMatch(cd -> cd.getDocumentVersion().getProcessingStatus() == ProcessingStatus.UPLOADED);
        return anyUnextracted ? 0.65 : 1.0;
    }

    private double computeSourceReliability(VerificationLabel label, List<CaseDocument> docs) {
        return switch (label) {
            case LIVE_VERIFIED -> 1.0;
            case DEMO_SIMULATED -> 0.75;
            case MANUAL_VERIFICATION -> docs.isEmpty() ? 0.50 : 0.70;
            case NEEDS_REVIEW, UNAVAILABLE, NOT_INTEGRATED -> 0.45;
        };
    }

    private double round4(double val) {
        return Math.round(Math.max(0.0, Math.min(1.0, val)) * 10000.0) / 10000.0;
    }
}
