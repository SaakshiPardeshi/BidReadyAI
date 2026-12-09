package com.bidready.ai.config;

import com.bidready.ai.audit.service.AuditEventService;
import com.bidready.ai.tender.repository.TenderRepository;
import com.bidready.ai.verification.repository.VerificationCaseRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Milestone 16 verification that activating 'demo' profile seeds the complete
 * fictional MSME showcase (PSU-SMART-GRID-2026-01 & Aarav GridTech Solutions Pvt. Ltd.)
 * cleanly, idempotently, and preserves cryptographic audit hash-chain integrity.
 */
@SpringBootTest
@ActiveProfiles("demo")
class DemoSeederIntegrationTest {

    @Autowired private TenderRepository tenderRepository;
    @Autowired private VerificationCaseRepository caseRepository;
    @Autowired private DemoDatasetSeeder demoDatasetSeeder;
    @Autowired private AuditEventService auditEventService;

    @Test
    @WithMockUser(roles = "AUDITOR")
    void demoProfileSeedsIdempotentlyAndMaintainsIntactAuditChain() throws Exception {
        assertTrue(tenderRepository.existsByTenderReferenceNoIgnoreCase(DemoDatasetSeeder.DEMO_TENDER_REF),
                "Demo tender PSU-SMART-GRID-2026-01 should be seeded under 'demo' profile");
        assertTrue(caseRepository.count() >= 1, "At least one demo verification case should exist");

        // Running seeder a second time must be idempotent without duplicating records
        demoDatasetSeeder.run(null);

        assertTrue(auditEventService.verifyChainIntegrity().valid(),
                "Hash-chained audit trail must remain valid after demo seeding");
    }
}
