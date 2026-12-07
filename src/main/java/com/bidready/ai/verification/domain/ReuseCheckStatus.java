package com.bidready.ai.verification.domain;

public enum ReuseCheckStatus {
    VALID_FOR_TENDER,
    EXPIRED,
    OUTDATED_FY,
    SCOPE_MISMATCH,
    NEEDS_FRESH_UPLOAD
}
