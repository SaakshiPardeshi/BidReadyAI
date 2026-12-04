# BidReady AI — Final Architecture, Package Structure, API & Security Design (Milestone 2)

**Verified Stack Alignment (Updated per User Direction):**
- **Runtime:** Java 25 LTS (`C:\Program Files\Java\jdk-25.0.5.0.3` verified on host)
- **Framework:** Spring Boot 4.x (Spring Framework 7, Jakarta EE 11, explicit `spring-boot-starter-flyway`)
- **UI:** Vaadin Flow 25 (`vaadin-spring-boot-starter` 25.3.x)
- **AI & RAG:** Spring AI 2.x (`spring-ai-starter-vector-store-pgvector` + configurable Ollama / OpenAI-compatible Chat & Embedding models)
- **Database:** PostgreSQL 16 + `pgvector`

---

## 1. Layered Modular Monolith Architecture

BidReady AI separates concerns into strict vertical domain modules and horizontal architectural layers:

1. **Vaadin Flow UI Layer (`ui`)**: Server-side Java views (`@Route`). Views hold **no business logic or SQL**—they bind to DTOs and delegate strictly to Application Services.
2. **REST API Layer (`*/web`)**: Thin `@RestController` classes handling HTTP binding, `@Valid` DTO validation, pagination (`Pageable`), and standardized `ApiResponse<T>` envelopes.
3. **Security Layer (`auth`, `config`)**: Spring Security 6 filter chain, BCrypt password hashing, `@EnableMethodSecurity` (`@PreAuthorize`), Vaadin `VaadinWebSecurity`, and `AccessGuardService` for row-level bidder isolation.
4. **Application & Domain Service Layer**: Transactional orchestration (`@Transactional`), domain invariants, workflow state transitions.
5. **Document Processing Layer (`document/processing`, `document/storage`)**: Tika magic-byte inspection, UUID path-safe vault storage, SHA-256 hashing, PDFBox page extraction, Tess4J OCR fallback.
6. **AI & RAG Layer (`ai`)**: Spring AI `ChatClient` & `VectorStore` (`pgvector`) with strict `BeanOutputConverter` schemas, `AiOutputValidator` anti-hallucination checks, and scoped retrieval filters.
7. **Deterministic Core Engines (`compliance`, `verification/crossdoc`, `risk`)**: Pure, testable Java logic for thresholds, expiry math, PAN/GSTIN normalization, weighted scoring, and 10-category risk classification.
8. **External Integration Layer (`integration`)**: Adapter SPI (`ExternalVerificationAdapter`), registry, timeout/retry/rate-limit executor, and clearly labeled `DEMO_SIMULATED` Indian procurement connectors.
9. **Audit & Reporting Layer (`audit`, `reporting`)**: SHA-256 hash-chained `audit_events` writer/verifier and OpenPDF report generators.

---

## 2. Package Structure (`com.bidready.ai`)

```text
src/main/java/com/bidready/ai/
├── BidReadyApplication.java
├── config/                  # SecurityConfig, VaadinSecurityConfig, AsyncConfig, AiConfig, StorageProperties
├── common/                  # BaseEntity, ApiResponse, ErrorResponse, GlobalExceptionHandler, SecurityUtils
├── auth/                    # User, Role, Organization, AuthController, UserAdminService, AccessGuardService
├── bidder/                  # Bidder, BidderProfile, BidderRegistration, BidderFinancial, DigitalTwinService
├── tender/                  # Tender, TenderVersion, TenderRequirement, RequirementReviewService, ChangeImpactService
├── document/
│   ├── domain/              # Document, DocumentVersion, ExtractedDocumentField
│   ├── processing/          # FileSecurityValidator, PdfBoxTextExtractor, Tess4jOcrService
│   ├── storage/             # SecureLocalVaultStorageService
│   ├── service/             # DocumentService, DocumentExtractionService
│   └── web/                 # DocumentController
├── ai/                      # Prompts, Structured DTOs, AiOutputValidator, TenderRagIngestionService, GroundedCopilotService
├── compliance/              # ComplianceRule SPI, RuleRegistry, DeterministicComplianceEngine, WeightedComplianceScoringService
├── verification/            # VerificationCase, CrossDocumentComparator, EvidenceLineageService, ConfidenceCalculator, ReadinessSimulator
├── risk/                    # RiskAssessmentService, GapClosureService, RecommendationService
├── review/                  # OfficerReviewService, ClarificationService, HumanDecisionService
├── integration/             # ExternalVerificationAdapter SPI, ResilientIntegrationExecutor, 14 DEMO_SIMULATED adapters
├── audit/                   # AuditTrailService, AuditIntegrityVerifier, AuditController
├── reporting/               # OpenPDF report services (Bidder, Officer, Audit, GapClosure) & ReportController
├── analytics/               # DashboardMetricsService, RoiAnalyticsService
└── ui/                      # MainAppLayout + 21 Vaadin Flow Views
```

---

## 3. Role-Based Access Control (RBAC) & Data Isolation Matrix

| Capability / Resource | `SYSTEM_ADMIN` | `PROCUREMENT_OFFICER` | `VERIFICATION_ANALYST` | `BIDDER` | `AUDITOR` |
| :--- | :---: | :---: | :---: | :---: | :---: |
| User, Role & System Settings Admin | Full | - | - | - | - |
| Integration Registry Config | Full | Read | Read | - | Read |
| Tender Create / Upload / Analyze | - | Full | Read | Read (Published) | Read |
| Requirement Human Review | - | Approve / Edit / Reject | Suggest / Annotate | - | Read |
| Bidder Profile & Document Vault | - | Read (Submitted Cases) | Read (Assigned Cases) | **Own Org Only** | Read |
| Readiness Simulation (Dry Run) | - | - | - | **Own Org Only** | - |
| Run Official Verification Case | - | Full | Run / Re-run | - | - |
| Cross-Doc & Risk Investigation | - | Read / Review | Investigate / Annotate | Own Gaps Only | Read |
| Officer Override & Final Decision | - | **Full (Reason Req.)** | - | - | Read |
| Officer RAG Copilot | - | Full | Full | - | Read |
| Audit Trail & Integrity Verify | Read | Read (Case) | Read (Case) | Own Events | **Full Read + Verify** |
| PDF Reports | - | Officer / Audit / Gap | Officer / Gap | Own Bidder / Gap | Audit / Officer |

**Backend Enforcement Rules:**
1. Every REST controller and Vaadin view enforces `@RolesAllowed` / `@PreAuthorize`.
2. Every service method touching `Bidder`, `Document`, `DocumentVersion`, or `VerificationCase` calls `AccessGuardService` to validate organization ownership for `BIDDER` users.
3. No unauthenticated access is permitted except `/login`, `/api/auth/login`, `/actuator/health`, and Vaadin static assets.

---

## 4. Security Design Checklist

- **Password Security:** `BCryptPasswordEncoder(12)`. Demo seed passwords loaded only in `dev`/`demo` Spring profile.
- **File Upload Defense-in-Depth:**
  1. Max file size enforced at both Spring multipart (`25MB`) and validator level.
  2. Allowlist extensions (`.pdf`, `.png`, `.jpg`, `.jpeg`) + Apache Tika magic-byte MIME verification (`application/pdf`, `image/png`, `image/jpeg`).
  3. Storage filename generated strictly as `UUID + ".bin"`—original user filename stored only as sanitized metadata.
  4. Canonical path assertion: `targetPath.toAbsolutePath().normalize().startsWith(vaultRoot.toAbsolutePath().normalize())`.
  5. Downloads served through `DocumentController` / `StreamResource` with `Content-Disposition: attachment` and `X-Content-Type-Options: nosniff`.
- **Secrets Policy:** All secrets (`DB_PASSWORD`, `AI_API_KEY`, `JWT_SECRET`) read from environment variables; `.env` is gitignored.
- **API & Web Hardening:**
  - Standardized error handler (`@RestControllerAdvice`) returns clean JSON without stack traces or SQL details.
  - Rate limiting on `/api/auth/login` and integration endpoints.
  - CSRF enabled on Vaadin browser routes; stateless signed Bearer JWT (or explicit API token) for `/api/**` programmatic clients.

---

## 5. REST API Conventions & Endpoint Contract Summary

All REST responses use a consistent wrapper:
```json
{
  "timestamp": "2026-11-27T11:30:00Z",
  "status": 200,
  "message": "OK",
  "data": { ... },
  "error": null
}
```
Validation errors return `400 Bad Request` with field-level `ValidationError` list; unauthorized returns `401`; forbidden/cross-tenant access returns `403`; missing entity returns `404`; invalid state transition returns `409 Conflict`.

Core endpoint groups:
- `/api/auth/*` (`login`, `logout`, `me`)
- `/api/admin/users/*`, `/api/integrations/*`
- `/api/tenders/*` (`POST`, `GET`, `/{id}/documents`, `/{id}/analyze`, `/{id}/requirements`, `/{id}/diff`)
- `/api/bidders/*` (`POST`, `GET`, `PUT`, `/{id}/digital-twin`)
- `/api/documents/*` (`upload`, `/{id}`, `/{id}/download`, `/{id}/extracted-data`, `/{id}/verify`)
- `/api/verification-cases/*` (`POST`, `GET`, `/{id}/run`, `/{id}/simulate`, `/{id}/results`, `/{id}/reviews`, `/{id}/override`, `/{id}/decision`, `/{id}/copilot/ask`)
- `/api/compliance/{caseId}/*` (`dashboard`, `requirements`, `cross-checks`, `risks`, `lineage`, `gaps`)
- `/api/reports/{caseId}/generate`, `/api/reports/{reportId}/download`
- `/api/audit/{caseId}`, `/api/audit/{caseId}/verify-integrity`
