package com.bidready.ai.compliance.engine;

import com.bidready.ai.common.VerificationLabel;
import com.bidready.ai.compliance.domain.ComplianceStatus;

import java.util.List;
import java.util.Map;

/**
 * Deterministic evaluation outcome produced by a ComplianceRule.
 */
public record RuleEvaluationOutcome(
        String ruleCode,
        String ruleVersion,
        ComplianceStatus status,
        VerificationLabel verificationLabel,
        String explanation,
        Map<String, Object> calculationDetails,
        List<Map<String, Object>> evidenceRefs,
        boolean requiresHumanReview
) {
}
