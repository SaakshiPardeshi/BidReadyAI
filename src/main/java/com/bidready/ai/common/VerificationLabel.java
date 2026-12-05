package com.bidready.ai.common;

/**
 * Standardized verification provenance labels matching Flyway V1 CHECK constraints.
 * Clearly distinguishes real portal verification from simulated or manual checks.
 */
public enum VerificationLabel {
    LIVE_VERIFIED,
    DEMO_SIMULATED,
    MANUAL_VERIFICATION,
    UNAVAILABLE,
    NOT_INTEGRATED,
    NEEDS_REVIEW
}
