package com.bidready.ai.bidder;

import com.bidready.ai.auth.domain.Organization;
import com.bidready.ai.auth.domain.OrganizationType;
import com.bidready.ai.auth.domain.Role;
import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.domain.User;
import com.bidready.ai.auth.repository.OrganizationRepository;
import com.bidready.ai.auth.repository.RoleRepository;
import com.bidready.ai.auth.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Set;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests verifying Bidder Digital Twin CRUD, normalization, duplicate FY checks,
 * and strict cross-bidder tenant isolation.
 */
@SpringBootTest
@AutoConfigureMockMvc
class BidderDigitalTwinIsolationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @Test
    void bidderCanManageOwnDigitalTwinButIsBlockedFromOtherBidder() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Organization orgA = organizationRepository.save(
                new Organization("Bidder Alpha " + suffix, OrganizationType.BIDDER_ORG, "REG-A-" + suffix));
        Organization orgB = organizationRepository.save(
                new Organization("Bidder Beta " + suffix, OrganizationType.BIDDER_ORG, "REG-B-" + suffix));

        Role bidderRole = roleRepository.findByName(RoleName.BIDDER).orElseThrow();
        String emailA = "alpha-" + suffix + "@test.local";
        String emailB = "beta-" + suffix + "@test.local";
        userRepository.save(new User(orgA, emailA, "Alpha User", passwordEncoder.encode("Pass@12345"), Set.of(bidderRole)));
        userRepository.save(new User(orgB, emailB, "Beta User", passwordEncoder.encode("Pass@12345"), Set.of(bidderRole)));

        String tokenA = login(emailA, "Pass@12345");
        String tokenB = login(emailB, "Pass@12345");

        // Bidder A creates own Digital Twin
        MvcResult created = mockMvc.perform(post("/api/bidders")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "organizationId": "%s",
                                  "legalName": "Alpha Tech Pvt Ltd",
                                  "tradeName": "AlphaTech",
                                  "bidderType": "MSE_SMALL"
                                }
                                """.formatted(orgA.getId())))
                .andExpect(status().isCreated())
                .andReturn();
        String bidderAId = objectMapper.readTree(created.getResponse().getContentAsString())
                .path("data").path("bidderId").asString();

        // Bidder A updates PAN (lowercase input normalized to uppercase)
        var rnd = java.util.concurrent.ThreadLocalRandom.current();
        StringBuilder panLetters = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            panLetters.append((char) ('A' + rnd.nextInt(26)));
        }
        String randomPan = panLetters.toString() + String.format("%04d", rnd.nextInt(10000)) + (char) ('A' + rnd.nextInt(26));
        mockMvc.perform(put("/api/bidders/" + bidderAId)
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "pan": "%s",
                                  "gstin": "27%s1Z5",
                                  "isMse": true,
                                  "isMiiLocalVendor": true,
                                  "localContentPct": 65.00,
                                  "yearsInOperation": 5
                                }
                                """.formatted(randomPan.toLowerCase(), randomPan)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.panNormalized").value(randomPan))
                .andExpect(jsonPath("$.data.isMse").value(true));

        // Bidder A adds FY 2024-2025, duplicate returns 409 Conflict
        String fyPayload = """
                {
                  "financialYear": "2024-2025",
                  "annualTurnoverInr": 28500000.00,
                  "netWorthInr": 9500000.00,
                  "audited": true,
                  "caCertified": true
                }
                """;
        mockMvc.perform(post("/api/bidders/" + bidderAId + "/financials")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(fyPayload))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/bidders/" + bidderAId + "/financials")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(fyPayload))
                .andExpect(status().isConflict());

        // Bidder B CANNOT read or mutate Bidder A's Digital Twin (403 Forbidden)
        mockMvc.perform(get("/api/bidders/" + bidderAId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/bidders/" + bidderAId + "/registrations")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"registrationType":"GST","registrationNum":"27ABCDE1234F1Z5"}
                                """))
                .andExpect(status().isForbidden());
    }

    private String login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return root.path("data").path("accessToken").asString();
    }
}
