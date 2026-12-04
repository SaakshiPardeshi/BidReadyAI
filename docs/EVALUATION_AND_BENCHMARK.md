# BidReady AI — Verification Evaluation & Benchmark Report

**Environment Tested:** Java 25 (`jdk-25.0.5.0.3`), Spring Boot 4.2.0, Vaadin 25.3.6, Spring AI 2.1.0, PostgreSQL 16 + `pgvector` (`bidready-pgvector`), Apache PDFBox 3.0.3, Tess4J 5.13.0, OpenPDF 2.0.3.  
**Test Execution Command:** `.\mvnw.cmd test` (Maven Surefire)  
**Observed Result:** **57 tests run, 0 failures, 0 errors, 0 skipped** across **21 test classes** (`01:41 min` total build & test time).

---

## 1. Per-Suite Measured Execution Results (Surefire Reports)

| Test Suite | Tests Run | Failures / Errors / Skipped | Measured Time |
| :--- | :---: | :---: | :---: |
| `TwentyScenarioBenchmarkTest` | 20 | 0 / 0 / 0 | 30.40 s |
| `AiExtractionAndReviewIntegrationTest` | 1 | 0 / 0 / 0 | 24.06 s |
| `BidReadyContextTest` | 1 | 0 / 0 / 0 | 4.690 s |
| `WorkspaceDashboardReportIntegrationTest` | 1 | 0 / 0 / 0 | 3.287 s |
| `RiskGapImpactCopilotTest` | 1 | 0 / 0 / 0 | 3.103 s |
| `VerificationCaseFlowIntegrationTest` | 1 | 0 / 0 / 0 | 3.070 s |
| `AuditAndLineageIntegrationTest` | 1 | 0 / 0 / 0 | 2.838 s |
| `PdfAndOcrExtractionTest` | 4 | 0 / 0 / 0 | 2.143 s |
| `DocumentVaultControllerTest` | 1 | 0 / 0 / 0 | 2.045 s |
| `IntegrationAdapterResilienceTest` | 2 | 0 / 0 / 0 | 1.827 s |
| `BidderDigitalTwinIsolationTest` | 1 | 0 / 0 / 0 | 1.590 s |
| `CrossDocumentVerificationIntegrationTest` | 1 | 0 / 0 / 0 | 1.578 s |
| `AuthAndRbacSecurityTest` | 3 | 0 / 0 / 0 | 1.430 s |
| `TenderServiceAndControllerTest` | 1 | 0 / 0 / 0 | 1.105 s |
| `ComplianceRulesAndScoringTest` | 3 | 0 / 0 / 0 | 0.652 s |
| `SecureVaultStorageTest` | 2 | 0 / 0 / 0 | 0.045 s |
| `FileSecurityValidatorTest` | 4 | 0 / 0 / 0 | 0.023 s |
| `AccessGuardServiceTest` | 3 | 0 / 0 / 0 | 0.014 s |
| `AiOutputValidatorTest` | 2 | 0 / 0 / 0 | 0.009 s |
| `CrossDocumentComparatorTest` | 3 | 0 / 0 / 0 | 0.004 s |
| `EnvironmentSanityTest` | 1 | 0 / 0 / 0 | 0.003 s |

---

## 2. 20-Scenario Verification Matrix (`TwentyScenarioBenchmarkTest`)

All 20 end-to-end scenarios passed against live PostgreSQL + Flyway + PDFBox + Tess4J OCR + Spring Security:

1. **Correct documents:** Compliant evidence & Digital Twin -> `VERIFIED_COMPLIANT`, case `READY_FOR_DECISION`.
2. **Missing document:** Required `BIS_CERT` omitted -> `MISSING_EVIDENCE`, `hasCriticalBlocker = true`.
3. **Expired certificate:** Past `expiryDate` on `ISO_CERT` -> `VERIFIED_NON_COMPLIANT`, `ReuseCheckStatus = EXPIRED`.
4. **Wrong PAN:** PAN vs GSTIN-embedded PAN mismatch -> cross-check `PAN_VS_GSTIN` flags `MATERIAL_INCONSISTENCY`.
5. **Wrong GSTIN:** Two documents declare conflicting GSTINs -> cross-check flags `MATERIAL_INCONSISTENCY`.
6. **Name mismatch:** Divergent entity names (`Precision Grid Pvt. Ltd.` vs `Unrelated Ocean Logistics Pvt. Ltd.`) -> cross-check `COMPANY_NAME` flags `MATERIAL_INCONSISTENCY`.
7. **Turnover below threshold:** `LARGE_ENTERPRISE` bidder INR 1.2 Cr vs 2.5 Cr requirement -> `VERIFIED_NON_COMPLIANT`.
8. **Turnover above threshold:** INR 4.5 Cr vs 2.5 Cr requirement -> `VERIFIED_COMPLIANT`.
9. **Wrong financial year:** Outdated `2019-2020` turnover cert -> `DocumentFreshnessService` flags `OUTDATED_FY`.
10. **Experience deficiency:** Non-MSE bidder with 1 year vs 3 years minimum -> `VERIFIED_NON_COMPLIANT`.
11. **OEM authorization missing:** `AUTHORIZED_RESELLER` lacking `OEM_AUTH` -> `MISSING_EVIDENCE` & critical blocker.
12. **Local-content deficiency:** `30.00%` declared vs `50%` Class-I threshold -> `VERIFIED_NON_COMPLIANT`.
13. **Poor OCR:** Blank/low-contrast scanned PDF -> low OCR confidence (`< 0.65`) triggers human review recommendation.
14. **Scanned PDF:** Image-only PDF -> Tess4J OCR extracts readable `GSTIN` text (`ExtractionMethod.TESS4J_OCR`).
15. **Corrupted PDF:** Malformed PDF stream -> marked `CORRUPTED_OR_UNREADABLE` gracefully; rule evaluates `UNVERIFIABLE`.
16. **Ambiguous document:** `ISO_CERT` without expiry metadata -> `NEEDS_MANUAL_REVIEW`.
17. **Conflicting documents:** Conflicting turnover numbers across `TURNOVER_CERT` and `FINANCIAL_STATEMENT` -> cross-doc inconsistency + `REVIEW_REQUIRED`.
18. **External source unavailable:** `LIVE_CONFIGURED` adapter without authorized URL -> `VerificationLabel.UNAVAILABLE` (`HTTP 503`).
19. **Integration timeout:** Simulated timeout exhausts configured retries -> `VerificationLabel.UNAVAILABLE` (`HTTP 504`).
20. **Unauthorized access & ROI measurement:** Bidder blocked with `403 Forbidden` on audit integrity, integration config, and final case decision; `GET /api/dashboard/roi` returns real `MEASURED_ASSISTED` evaluation counts.

---

## 3. Honest Evaluation Notes & Scope Boundaries

- **Verification ROI Tracking (`RoiMetricsService` & `verification_roi_metrics`):** Each call to `VerificationCaseService.runComplianceEvaluation` records actual `MEASURED_ASSISTED` latency (in seconds), documents processed, requirements evaluated, cross-checks executed, discrepancies detected, and manual review flags. Historical `BASELINE_MANUAL` comparison seconds remain `NULL` unless populated from a documented manual time-study—percentage effort reduction claims are not fabricated.
- **AI / RAG Mode:** When `AI_API_KEY` is omitted in offline test runs, `DeterministicFallbackExtractor` and `GroundedCopilotService` execute deterministic clause/regex and scoped lexical retrieval cleanly; live OpenAI-compatible LLM & `pgvector` semantic retrieval activate automatically when `AI_API_KEY` is set.
- **External Registries:** All 14 Layer-3 connectors default to `DEMO_SIMULATED` and explicitly label results `DEMO_SIMULATED`, `NOT_INTEGRATED`, or `UNAVAILABLE`—never `LIVE_VERIFIED`.
