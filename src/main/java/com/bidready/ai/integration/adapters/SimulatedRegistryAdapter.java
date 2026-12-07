package com.bidready.ai.integration.adapters;

import com.bidready.ai.common.VerificationLabel;
import com.bidready.ai.integration.spi.ExternalVerificationAdapter;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Reusable base for sandbox-honest DEMO_SIMULATED connectors with deterministic
 * format checks and fault-injection hooks (SIM_TIMEOUT / SIM_TRANSIENT_FAIL) for resilience testing.
 */
public class SimulatedRegistryAdapter implements ExternalVerificationAdapter {

    private final String code;
    private final String registryName;
    private final Predicate<String> identifierFormatCheck;

    public SimulatedRegistryAdapter(String code, String registryName, Predicate<String> identifierFormatCheck) {
        this.code = code;
        this.registryName = registryName;
        this.identifierFormatCheck = identifierFormatCheck;
    }

    @Override
    public String providerCode() {
        return code;
    }

    @Override
    public AdapterVerificationResponse verify(AdapterVerificationRequest request) {
        String id = request.identifier() != null ? request.identifier().trim() : "";

        // Controlled deterministic fault injection hooks for verifying timeout & retry policies
        if ("SIM_TIMEOUT".equalsIgnoreCase(id)) {
            try {
                Thread.sleep(250);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
            throw new IllegalStateException("Simulated upstream timeout on " + code);
        }
        if ("SIM_ERROR".equalsIgnoreCase(id)) {
            throw new IllegalStateException("Simulated upstream HTTP 503 from " + registryName);
        }

        boolean formatValid = !id.isEmpty() && identifierFormatCheck.test(id.toUpperCase(Locale.ROOT));
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("registry", registryName);
        details.put("identifierChecked", id);
        details.put("legalName", request.legalName());
        details.put("formatValid", formatValid);
        details.put("note", "Sandbox DEMO_SIMULATED response — not connected to live external government API.");

        String summary = formatValid
                ? "[DEMO_SIMULATED] " + registryName + " format & sandbox check passed for '" + id + "'."
                : "[DEMO_SIMULATED] " + registryName + " rejected invalid/blank identifier '" + id + "'.";

        return new AdapterVerificationResponse(
                code,
                VerificationLabel.DEMO_SIMULATED,
                formatValid,
                formatValid ? 200 : 422,
                summary,
                details
        );
    }
}
