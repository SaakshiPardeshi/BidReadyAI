package com.bidready.ai.integration;

import com.bidready.ai.common.VerificationLabel;
import com.bidready.ai.integration.adapters.SimulatedRegistryAdapter;
import com.bidready.ai.integration.domain.IntegrationConfig;
import com.bidready.ai.integration.domain.IntegrationMode;
import com.bidready.ai.integration.service.ResilientIntegrationExecutor;
import com.bidready.ai.integration.spi.ExternalVerificationAdapter;
import com.bidready.ai.integration.spi.ExternalVerificationAdapter.AdapterVerificationRequest;
import com.bidready.ai.integration.spi.ExternalVerificationAdapter.AdapterVerificationResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Milestone 14 tests covering:
 * 1. Resilience wrapper timeout, retry exhaustion & transient recovery
 * 2. Honest DEMO_SIMULATED / NOT_INTEGRATED / UNAVAILABLE provenance labeling
 * 3. Registry listing all 14 connectors, execution logging & SYSTEM_ADMIN RBAC
 */
@SpringBootTest
@AutoConfigureMockMvc
class IntegrationAdapterResilienceTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @Test
    void resilienceWrapperHandlesTimeoutRetrySuccessDisabledAndBlankLiveUrl() {
        ResilientIntegrationExecutor executor = new ResilientIntegrationExecutor();
        ExternalVerificationAdapter gstn = new SimulatedRegistryAdapter("GSTN", "GSTN Sandbox", id -> id.length() == 15);

        // 1. Timeout & retry exhaustion (SIM_TIMEOUT sleeps 250ms, timeoutMs=40, maxRetries=2 -> 3 attempts)
        IntegrationConfig tightCfg = new IntegrationConfig("GSTN", "GSTN", IntegrationMode.DEMO_SIMULATED, 40, 2, 60);
        var timeoutOutcome = executor.execute(gstn, tightCfg,
                new AdapterVerificationRequest(null, "SIM_TIMEOUT", "Demo Co", Map.of()));
        assertFalse(timeoutOutcome.verified());
        assertEquals(VerificationLabel.UNAVAILABLE, timeoutOutcome.verificationLabel());
        assertEquals(504, timeoutOutcome.httpStatus());
        assertEquals(3, timeoutOutcome.attemptsUsed());

        // 2. Transient failure recovery on 3rd attempt
        AtomicInteger calls = new AtomicInteger(0);
        ExternalVerificationAdapter flaky = new ExternalVerificationAdapter() {
            @Override public String providerCode() { return "PAN"; }
            @Override public AdapterVerificationResponse verify(AdapterVerificationRequest req) {
                if (calls.incrementAndGet() < 3) {
                    throw new IllegalStateException("Transient upstream glitch");
                }
                return new AdapterVerificationResponse("PAN", VerificationLabel.DEMO_SIMULATED, true, 200, "Recovered", Map.of());
            }
        };
        var recovered = executor.execute(flaky,
                new IntegrationConfig("PAN", "PAN", IntegrationMode.DEMO_SIMULATED, 1000, 2, 60),
                new AdapterVerificationRequest(null, "AABCA1234E", "Demo Co", Map.of()));
        assertTrue(recovered.verified());
        assertEquals(3, recovered.attemptsUsed());
        assertEquals(VerificationLabel.DEMO_SIMULATED, recovered.verificationLabel());

        // 3. DISABLED returns NOT_INTEGRATED cleanly
        var disabled = executor.execute(gstn,
                new IntegrationConfig("GSTN", "GSTN", IntegrationMode.DISABLED, 1000, 1, 60),
                new AdapterVerificationRequest(null, "27AABCM1234D1Z5", "Demo Co", Map.of()));
        assertEquals(VerificationLabel.NOT_INTEGRATED, disabled.verificationLabel());

        // 4. LIVE_CONFIGURED without endpointUrl degrades honestly to UNAVAILABLE
        var liveNoUrl = executor.execute(gstn,
                new IntegrationConfig("GSTN", "GSTN", IntegrationMode.LIVE_CONFIGURED, 1000, 1, 60),
                new AdapterVerificationRequest(null, "27AABCM1234D1Z1", "Demo Co", Map.of()));
        assertEquals(VerificationLabel.UNAVAILABLE, liveNoUrl.verificationLabel());

        // 5. LIVE_CONFIGURED SSRF guard rejects loopback/HTTP endpoints
        IntegrationConfig unsafeLiveCfg = new IntegrationConfig("GSTN", "GSTN", IntegrationMode.LIVE_CONFIGURED, 1000, 0, 60);
        unsafeLiveCfg.setEndpointUrl("https://127.0.0.1/api/gst");
        var ssrfBlocked = executor.execute(gstn, unsafeLiveCfg,
                new AdapterVerificationRequest(null, "27AABCM1234D1Z1", "Demo Co", Map.of()));
        assertFalse(ssrfBlocked.verified());
        assertEquals(VerificationLabel.UNAVAILABLE, ssrfBlocked.verificationLabel());
        assertEquals(400, ssrfBlocked.httpStatus());
    }

    @Test
    void all14ConnectorsExecuteWithHonestLabelsLogsAndAdminRbac() throws Exception {
        String officerToken = login("officer@bidready.local", "Officer@12345");
        String adminToken = login("admin@bidready.local", "Admin@12345");
        String bidderToken = login("bidder@bidready.local", "Bidder@12345");

        // Bidder cannot inspect integration registry
        mockMvc.perform(get("/api/integrations")
                        .header("Authorization", "Bearer " + bidderToken))
                .andExpect(status().isForbidden());

        // Officer sees all 14 seeded DEMO_SIMULATED connectors
        MvcResult listRes = mockMvc.perform(get("/api/integrations")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode configs = objectMapper.readTree(listRes.getResponse().getContentAsString()).path("data");
        assertEquals(14, configs.size(), "Expected all 14 seeded external verification connectors");

        // Execute GSTN valid (Mod-36 check digit '1'), GSTN invalid checksum, & PAN invalid verification calls
        mockMvc.perform(post("/api/integrations/GSTN/verify")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"27AABCM1234D1Z1\",\"legalName\":\"Demo Enterprises\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verificationLabel").value("DEMO_SIMULATED"))
                .andExpect(jsonPath("$.data.verified").value(true))
                .andExpect(jsonPath("$.data.httpStatus").value(200));

        mockMvc.perform(post("/api/integrations/GSTN/verify")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"27AABCM1234D1Z5\",\"legalName\":\"Demo Enterprises\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verified").value(false))
                .andExpect(jsonPath("$.data.httpStatus").value(422));

        mockMvc.perform(post("/api/integrations/PAN/verify")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"BADPAN\",\"legalName\":\"Demo Enterprises\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verificationLabel").value("DEMO_SIMULATED"))
                .andExpect(jsonPath("$.data.verified").value(false))
                .andExpect(jsonPath("$.data.httpStatus").value(422));

        // Officer cannot modify integration mode; SYSTEM_ADMIN can toggle DISABLED -> NOT_INTEGRATED and restore
        mockMvc.perform(patch("/api/integrations/GEM")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mode\":\"DISABLED\"}"))
                .andExpect(status().isForbidden());

        try {
            mockMvc.perform(patch("/api/integrations/GEM")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"mode\":\"DISABLED\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.mode").value("DISABLED"));

            mockMvc.perform(post("/api/integrations/GEM/verify")
                            .header("Authorization", "Bearer " + officerToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"identifier\":\"GEM-SELLER-99\",\"legalName\":\"Demo Enterprises\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.verificationLabel").value("NOT_INTEGRATED"));
        } finally {
            mockMvc.perform(patch("/api/integrations/GEM")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"mode\":\"DEMO_SIMULATED\"}"))
                    .andExpect(status().isOk());
        }

        // Verify logs recorded
        mockMvc.perform(get("/api/integrations/logs")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0]").exists());
    }

    private String login(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("accessToken").asString();
    }
}
