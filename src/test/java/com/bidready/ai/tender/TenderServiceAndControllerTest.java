package com.bidready.ai.tender;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests covering tender creation, corrigendum versioning, manual requirements,
 * draft visibility isolation, and officer-only RBAC enforcement.
 */
@SpringBootTest
@AutoConfigureMockMvc
class TenderServiceAndControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @Test
    void officerCreatesDraftTenderHidesFromBidderUntilPublishedAndSupportsCorrigendum() throws Exception {
        String officerToken = login("officer@bidready.local", "Officer@12345");
        String bidderToken = login("bidder@bidready.local", "Bidder@12345");
        String ref = "TND-TEST-" + UUID.randomUUID().toString().substring(0, 8);

        // Bidder cannot create tenders (403)
        mockMvc.perform(post("/api/tenders")
                        .header("Authorization", "Bearer " + bidderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tenderReferenceNo": "%s",
                                  "title": "Unauthorized Tender",
                                  "procurementCategory": "GOODS"
                                }
                                """.formatted(ref)))
                .andExpect(status().isForbidden());

        // Officer creates draft tender (auto-creates v1)
        MvcResult createRes = mockMvc.perform(post("/api/tenders")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tenderReferenceNo": "%s",
                                  "title": "Smart Metering Gateways Supply",
                                  "departmentName": "Grid Operations",
                                  "procurementCategory": "GOODS",
                                  "estimatedValueInr": 50000000.00,
                                  "mseExemptionAllowed": true,
                                  "miiPreferenceApplicable": true
                                }
                                """.formatted(ref)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.versions[0].versionNumber").value(1))
                .andReturn();

        JsonNode createdData = objectMapper.readTree(createRes.getResponse().getContentAsString()).path("data");
        String tenderId = createdData.path("id").asString();
        String v1Id = createdData.path("versions").get(0).path("id").asString();

        // Draft tender is blocked from Bidder (403)
        mockMvc.perform(get("/api/tenders/" + tenderId)
                        .header("Authorization", "Bearer " + bidderToken))
                .andExpect(status().isForbidden());

        // Officer adds a manual requirement to v1
        mockMvc.perform(post("/api/tenders/versions/" + v1Id + "/requirements")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "requirementCode": "REQ-FIN-01",
                                  "title": "Minimum Average Turnover",
                                  "description": "Bidder must have minimum 2.5 Cr average turnover",
                                  "originalClause": "Clause 4.1: Minimum average annual turnover of INR 2.50 Crore.",
                                  "clauseReference": "Clause 4.1",
                                  "pageNumber": 4,
                                  "category": "FINANCIAL",
                                  "criticality": "CRITICAL_MANDATORY",
                                  "ruleCode": "RULE_TURNOVER_THRESHOLD",
                                  "thresholdNumeric": 25000000.00,
                                  "thresholdUnit": "INR",
                                  "requiredDocType": "TURNOVER_CERT"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.requirementCode").value("REQ-FIN-01"));

        // Officer publishes tender -> now visible to Bidder
        mockMvc.perform(post("/api/tenders/" + tenderId + "/publish")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PUBLISHED"));

        mockMvc.perform(get("/api/tenders/" + tenderId + "/requirements")
                        .header("Authorization", "Bearer " + bidderToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].requirementCode").value("REQ-FIN-01"));

        // Officer issues v2 corrigendum
        mockMvc.perform(post("/api/tenders/" + tenderId + "/versions")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "mseExemptionAllowed": false,
                                  "startupExemptionAllowed": false,
                                  "miiPreferenceApplicable": true,
                                  "changeSummary": "Corrigendum 1: Revised deadline and turnover exemption"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.versionNumber").value(2))
                .andExpect(jsonPath("$.data.active").value(true));
    }

    private String login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("accessToken").asString();
    }
}
