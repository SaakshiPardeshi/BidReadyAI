package com.bidready.ai.compliance.engine;

import com.bidready.ai.tender.domain.TenderRequirement;

/**
 * Strategy SPI for deterministic, versioned Java compliance rules.
 */
public interface ComplianceRule {

    String getRuleCode();

    String getRuleVersion();

    boolean supports(TenderRequirement requirement);

    RuleEvaluationOutcome evaluate(RuleEvaluationContext context);
}
