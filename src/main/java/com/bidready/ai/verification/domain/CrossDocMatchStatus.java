package com.bidready.ai.verification.domain;

public enum CrossDocMatchStatus {
    EXACT_MATCH,
    FORMATTING_DIFFERENCE,
    MINOR_INCONSISTENCY,
    MATERIAL_INCONSISTENCY,
    MISSING,
    UNABLE_TO_VERIFY,
    NEEDS_REVIEW
}
