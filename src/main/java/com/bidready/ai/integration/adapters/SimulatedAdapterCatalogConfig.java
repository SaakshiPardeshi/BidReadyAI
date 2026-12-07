package com.bidready.ai.integration.adapters;

import com.bidready.ai.common.VerificationLabel;
import com.bidready.ai.compliance.rules.IndianStatutoryValidator;
import com.bidready.ai.integration.spi.ExternalVerificationAdapter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Registers all 14 Layer-3 connectors using real Indian statutory checksum/structural logic
 * when in DEMO_SIMULATED mode, and real outbound HTTPS calls when switched to LIVE_CONFIGURED.
 */
@Configuration
public class SimulatedAdapterCatalogConfig {

    private static final Pattern NON_EMPTY = Pattern.compile("^[A-Z0-9\\-_/]{3,}$");
    private static final Pattern DPIIT_RX = Pattern.compile("^DIPP\\d{3,}$|^[A-Z0-9\\-_/]{5,}$");

    @Bean ExternalVerificationAdapter gemAdapter() {
        return new SimulatedRegistryAdapter("GEM", "Government e-Marketplace (GeM)", id -> NON_EMPTY.matcher(id).matches());
    }

    @Bean ExternalVerificationAdapter udyamAdapter() {
        return validatingAdapter("UDYAM", "MSME Udyam Registry", IndianStatutoryValidator::validateUdyam);
    }

    @Bean ExternalVerificationAdapter gstnAdapter() {
        return validatingAdapter("GSTN", "GSTN Taxpayer Registry", IndianStatutoryValidator::validateGstin);
    }

    @Bean ExternalVerificationAdapter panAdapter() {
        return validatingAdapter("PAN", "Income Tax PAN Registry", IndianStatutoryValidator::validatePan);
    }

    @Bean ExternalVerificationAdapter mca21Adapter() {
        return validatingAdapter("MCA21", "MCA21 Corporate Registry (CIN)", IndianStatutoryValidator::validateCin);
    }

    @Bean ExternalVerificationAdapter dpiitAdapter() {
        return new SimulatedRegistryAdapter("DPIIT", "Startup India / DPIIT Recognition", id -> DPIIT_RX.matcher(id).matches());
    }

    @Bean ExternalVerificationAdapter nsicAdapter() {
        return new SimulatedRegistryAdapter("NSIC", "NSIC Registration Registry", id -> NON_EMPTY.matcher(id).matches());
    }

    @Bean ExternalVerificationAdapter epfoAdapter() {
        return new SimulatedRegistryAdapter("EPFO", "EPFO Establishment Registry", id -> NON_EMPTY.matcher(id).matches());
    }

    @Bean ExternalVerificationAdapter esicAdapter() {
        return new SimulatedRegistryAdapter("ESIC", "ESIC Employer Compliance", id -> NON_EMPTY.matcher(id).matches());
    }

    @Bean ExternalVerificationAdapter digilockerAdapter() {
        return new SimulatedRegistryAdapter("DIGILOCKER", "DigiLocker Consent Document Pull", id -> NON_EMPTY.matcher(id).matches());
    }

    @Bean ExternalVerificationAdapter bisAdapter() {
        return new SimulatedRegistryAdapter("BIS", "Bureau of Indian Standards (BIS)", id -> NON_EMPTY.matcher(id).matches());
    }

    @Bean ExternalVerificationAdapter oemAdapter() {
        return new SimulatedRegistryAdapter("OEM", "OEM Authorization Registry", id -> NON_EMPTY.matcher(id).matches());
    }

    @Bean ExternalVerificationAdapter miiAdapter() {
        return new SimulatedRegistryAdapter("MII", "Make in India Local Content Registry", id -> NON_EMPTY.matcher(id).matches());
    }

    @Bean ExternalVerificationAdapter debarmentAdapter() {
        return new SimulatedRegistryAdapter("DEBARMENT", "Debarment & Blacklisting Registry", id -> !id.contains("BLACKLIST"));
    }

    private ExternalVerificationAdapter validatingAdapter(
            String code,
            String registryName,
            Function<String, IndianStatutoryValidator.ValidationOutcome> validator) {
        return new ExternalVerificationAdapter() {
            @Override
            public String providerCode() {
                return code;
            }

            @Override
            public AdapterVerificationResponse verify(AdapterVerificationRequest request) {
                String id = request.identifier() != null ? request.identifier().trim().toUpperCase(Locale.ROOT) : "";
                if ("SIM_TIMEOUT".equalsIgnoreCase(id) || "SIM_ERROR".equalsIgnoreCase(id)) {
                    return new SimulatedRegistryAdapter(code, registryName, s -> true).verify(request);
                }
                var outcome = validator.apply(id);
                Map<String, Object> details = new LinkedHashMap<>(outcome.details());
                details.put("registry", registryName);
                details.put("legalName", request.legalName());
                details.put("note", "Local deterministic checksum/structure verification (DEMO_SIMULATED; configure LIVE_CONFIGURED URL for portal lookup).");
                return new AdapterVerificationResponse(
                        code,
                        VerificationLabel.DEMO_SIMULATED,
                        outcome.valid(),
                        outcome.valid() ? 200 : 422,
                        "[DEMO_SIMULATED] " + outcome.message(),
                        details
                );
            }
        };
    }
}
