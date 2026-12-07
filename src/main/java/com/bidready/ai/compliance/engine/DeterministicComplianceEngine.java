package com.bidready.ai.compliance.engine;

import com.bidready.ai.compliance.rules.DocumentPresenceRule;
import com.bidready.ai.tender.domain.TenderRequirement;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Resolves the appropriate versioned ComplianceRule for a TenderRequirement and executes it.
 */
@Service
public class DeterministicComplianceEngine {

    private final List<ComplianceRule> rules;
    private final DocumentPresenceRule fallbackRule;

    public DeterministicComplianceEngine(List<ComplianceRule> rules, DocumentPresenceRule fallbackRule) {
        this.rules = rules;
        this.fallbackRule = fallbackRule;
    }

    public RuleEvaluationOutcome evaluateRequirement(RuleEvaluationContext context) {
        TenderRequirement req = context.requirement();
        ComplianceRule selected = rules.stream()
                .filter(r -> r.supports(req))
                .findFirst()
                .orElse(fallbackRule);
        return selected.evaluate(context);
    }
}
