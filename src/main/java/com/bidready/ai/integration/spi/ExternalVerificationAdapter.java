package com.bidready.ai.integration.spi;

import com.bidready.ai.common.VerificationLabel;

import java.util.Map;
import java.util.UUID;

/**
 * Service Provider Interface (SPI) for all Layer-3 external verification connectors.
 * Connectors MUST honestly report VerificationLabel (DEMO_SIMULATED vs LIVE_VERIFIED vs UNAVAILABLE).
 */
public interface ExternalVerificationAdapter {

    String providerCode();

    AdapterVerificationResponse verify(AdapterVerificationRequest request);

    record AdapterVerificationRequest(
            UUID caseId,
            String identifier,
            String legalName,
            Map<String, String> parameters
    ) {
    }

    record AdapterVerificationResponse(
            String providerCode,
            VerificationLabel verificationLabel,
            boolean verified,
            int httpStatus,
            String summary,
            Map<String, Object> details
    ) {
    }
}
