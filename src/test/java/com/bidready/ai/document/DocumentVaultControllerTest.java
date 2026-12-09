package com.bidready.ai.document;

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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full-stack MockMvc integration tests for Document Vault upload, versioning,
 * MIME spoofing rejection, safe download headers, and cross-bidder IDOR prevention.
 */
@SpringBootTest
@AutoConfigureMockMvc
class DocumentVaultControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @Test
    void uploadVersioningDownloadAndCrossBidderIsolationWorkEndToEnd() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Organization orgA = organizationRepository.save(
                new Organization("Vault Bidder A " + suffix, OrganizationType.BIDDER_ORG, "VA-" + suffix));
        Organization orgB = organizationRepository.save(
                new Organization("Vault Bidder B " + suffix, OrganizationType.BIDDER_ORG, "VB-" + suffix));

        Role bidderRole = roleRepository.findByName(RoleName.BIDDER).orElseThrow();
        String emailA = "va-" + suffix + "@test.local";
        String emailB = "vb-" + suffix + "@test.local";
        userRepository.save(new User(orgA, emailA, "Vault User A", passwordEncoder.encode("Pass@12345"), Set.of(bidderRole)));
        userRepository.save(new User(orgB, emailB, "Vault User B", passwordEncoder.encode("Pass@12345"), Set.of(bidderRole)));

        String tokenA = login(emailA, "Pass@12345");
        String tokenB = login(emailB, "Pass@12345");

        byte[] pdfV1 = "%PDF-1.7\nGST Certificate Version 1\n".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile fileV1 = new MockMultipartFile(
                "file", "../../gst_v1.pdf", "application/pdf", pdfV1);

        MvcResult uploadRes = mockMvc.perform(multipart("/api/documents/upload")
                        .file(fileV1)
                        .param("documentType", "GST_CERT")
                        .param("title", "GST Registration Certificate")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.currentVersion").value(1))
                .andExpect(jsonPath("$.data.versions[0].originalFilename").value("gst_v1.pdf"))
                .andReturn();

        String docId = objectMapper.readTree(uploadRes.getResponse().getContentAsString())
                .path("data").path("id").asString();

        // Upload v2
        byte[] pdfV2 = "%PDF-1.7\nGST Certificate Version 2 Updated\n".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile fileV2 = new MockMultipartFile(
                "file", "gst_v2.pdf", "application/pdf", pdfV2);
        mockMvc.perform(multipart("/api/documents/" + docId + "/versions")
                        .file(fileV2)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.versionNumber").value(2));

        // Download v2 with safe headers
        mockMvc.perform(get("/api/documents/" + docId + "/download")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(pdfV2));

        // Spoofed .pdf rejected with 400
        MockMultipartFile spoofed = new MockMultipartFile(
                "file", "malware.pdf", "application/pdf", "#!/bin/sh\nrm -rf /".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/documents/upload")
                        .file(spoofed)
                        .param("documentType", "PAN_CARD")
                        .param("title", "Fake PAN")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isBadRequest());

        // Bidder B blocked from reading or downloading Bidder A's doc (403 Forbidden)
        mockMvc.perform(get("/api/documents/" + docId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/documents/" + docId + "/download")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isForbidden());
    }

    private String login(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString())
                .path("data").path("accessToken").asString();
    }
}
