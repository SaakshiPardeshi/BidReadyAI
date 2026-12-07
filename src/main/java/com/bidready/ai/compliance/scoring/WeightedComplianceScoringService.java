package com.bidready.ai.compliance.scoring;

import com.bidready.ai.compliance.domain.ComplianceStatus;
import com.bidready.ai.compliance.domain.VerificationResult;
import com.bidready.ai.tender.domain.RequirementCriticality;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Transparent weighted compliance scoring engine.
 * Weights: CRITICAL_MANDATORY = 3.0, MANDATORY = 2.0, OPTIONAL_SCORED = 1.0.
 * Critical mandatory failures are ALWAYS surfaced as blockers regardless of overall percentage.
 */
@Service
public class WeightedComplianceScoringService {

    public ScoreSummary computeScore(List<VerificationResult> results) {
        double totalWeight = 0.0;
        double earnedPoints = 0.0;
        List<String> criticalBlockers = new ArrayList<>();
        List<Map<String, Object>> itemBreakdown = new ArrayList<>();
        int provisionalCount = 0;

        for (VerificationResult r : results) {
            if (r.getStatus() == ComplianceStatus.NOT_APPLICABLE) {
                continue;
            }
            RequirementCriticality criticality = r.getRequirement().getCriticality();
            double weight = weightFor(criticality);
            double multiplier = multiplierFor(r.getStatus());

            totalWeight += weight;
            earnedPoints += weight * multiplier;

            if (criticality == RequirementCriticality.CRITICAL_MANDATORY
                    && (r.getStatus() == ComplianceStatus.VERIFIED_NON_COMPLIANT
                    || r.getStatus() == ComplianceStatus.MISSING_EVIDENCE)) {
                criticalBlockers.add(r.getRequirement().getRequirementCode() + ": " + r.getRequirement().getTitle());
            }
            if (r.getStatus() == ComplianceStatus.NEEDS_MANUAL_REVIEW
                    || r.getStatus() == ComplianceStatus.UNVERIFIABLE
                    || r.getStatus() == ComplianceStatus.VERIFICATION_PENDING) {
                provisionalCount++;
            }

            Map<String, Object> line = new LinkedHashMap<>();
            line.put("requirementCode", r.getRequirement().getRequirementCode());
            line.put("criticality", criticality.name());
            line.put("status", r.getStatus().name());
            line.put("weight", weight);
            line.put("multiplier", multiplier);
            line.put("pointsEarned", Math.round(weight * multiplier * 100.0) / 100.0);
            itemBreakdown.add(line);
        }

        BigDecimal score = totalWeight == 0.0
                ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.valueOf((earnedPoints / totalWeight) * 100.0).setScale(2, RoundingMode.HALF_UP);

        boolean hasCriticalBlocker = !criticalBlockers.isEmpty();

        Map<String, Object> breakdown = new LinkedHashMap<>();
        breakdown.put("formula", "SUM(weight * statusMultiplier) / SUM(applicableWeights) * 100");
        breakdown.put("totalWeight", totalWeight);
        breakdown.put("earnedPoints", Math.round(earnedPoints * 100.0) / 100.0);
        breakdown.put("computedScore", score);
        breakdown.put("hasCriticalBlocker", hasCriticalBlocker);
        breakdown.put("criticalBlockers", criticalBlockers);
        breakdown.put("provisionalReviewItems", provisionalCount);
        breakdown.put("eligibilityGate", hasCriticalBlocker
                ? "ELIGIBILITY_BLOCKED_CRITICAL_FAILURE"
                : (provisionalCount > 0 ? "PROVISIONAL_PENDING_REVIEW" : "ELIGIBLE_DETERMINISTIC"));
        breakdown.put("items", itemBreakdown);

        return new ScoreSummary(score, hasCriticalBlocker, criticalBlockers, breakdown);
    }

    private double weightFor(RequirementCriticality criticality) {
        return switch (criticality) {
            case CRITICAL_MANDATORY -> 3.0;
            case MANDATORY -> 2.0;
            case OPTIONAL_SCORED -> 1.0;
        };
    }

    private double multiplierFor(ComplianceStatus status) {
        return switch (status) {
            case VERIFIED_COMPLIANT -> 1.00;
            case PARTIALLY_COMPLIANT -> 0.50;
            case NEEDS_MANUAL_REVIEW, UNVERIFIABLE, VERIFICATION_PENDING -> 0.25;
            case MISSING_EVIDENCE, VERIFIED_NON_COMPLIANT, NOT_APPLICABLE -> 0.00;
        };
    }

    public record ScoreSummary(
            BigDecimal overallScore,
            boolean hasCriticalBlocker,
            List<String> criticalBlockers,
            Map<String, Object> scoreBreakdown
    ) {
    }
}
