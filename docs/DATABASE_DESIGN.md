# BidReady AI — Database Architecture & Schema Specification (Milestone 2)

**Database Engine:** PostgreSQL 16 (`pgvector/pgvector:pg16` in Docker)  
**ORM / Persistence:** Hibernate 6 + Spring Data JPA (`spring.jpa.hibernate.ddl-auto=validate`)  
**Migration Tool:** Flyway (`src/main/resources/db/migration`)  

---

## 1. Design Principles Explained

1. **Flyway over Hibernate `ddl-auto=update`:**  
   In production-grade Java applications, Hibernate should **never** auto-alter tables (`update`/`create`). Instead, Flyway executes immutable, versioned SQL scripts (`V1__...`, `V2__...`) so every developer, test container, and production instance has the exact same schema, constraints, and indexes. Hibernate runs with `ddl-auto=validate` purely to verify Java `@Entity` mappings match the database.
2. **UUID Primary Keys (`UUID`) for Business Entities:**  
   Sequential integer IDs (`/api/documents/101`, `/api/documents/102`) make Insecure Direct Object Reference (IDOR) enumeration trivial. UUIDs prevent guessing sibling IDs, while backend ownership checks (`AccessGuardService`) still enforce strict authorization.
3. **`NUMERIC(19,2)` for Financial Amounts (`BigDecimal` in Java):**  
   Floating-point types (`FLOAT`, `DOUBLE`) introduce rounding errors (e.g., `25000000.00` becoming `24999999.9999`). All turnover, contract value, and threshold columns use exact decimal `NUMERIC(19,2)`.
4. **JSONB for Flexible Evidence Metadata (Not as a Lazy Dump):**  
   Core relationships and queryable attributes use strict relational columns and foreign keys. `JSONB` is used selectively for structured rule calculation traces, score breakdowns, and audit before/after snapshots.
5. **Embedding Vector Separation (`vector_store`):**  
   Different embedding models produce different vector dimensions (e.g., OpenAI `text-embedding-3-small` uses `1536`, whereas local Ollama `nomic-embed-text` uses `768`). Therefore, `V1` creates the core relational schema cleanly, and `pgvector` table initialization is handled via Spring AI's configurable `initialize-schema=true` (or a dimension-matched migration once the provider is locked).

---

## 2. Table Catalog & Cardinality Summary

| Domain | Table Name | Purpose | Key Relationships |
| :--- | :--- | :--- | :--- |
| **Identity** | `organizations` | Procuring entities & bidder companies | `1:N` with `users`, `1:1` optional with `bidders` |
| **Identity** | `users` | Authenticated platform users (BCrypt passwords) | `N:1` -> `organizations`, `M:N` -> `roles` |
| **Identity** | `roles` | Fixed 5 RBAC roles (`SYSTEM_ADMIN`, `PROCUREMENT_OFFICER`, `VERIFICATION_ANALYST`, `BIDDER`, `AUDITOR`) | `M:N` -> `users` via `user_roles` |
| **Identity** | `user_roles` | Join table linking users and roles | Composite PK `(user_id, role_id)` |
| **Bidder Twin** | `bidders` | Core bidder entity linked to an organization | `1:1` -> `organizations`, `1:1` -> `bidder_profiles` |
| **Bidder Twin** | `bidder_profiles` | Digital Twin business identity (PAN, GSTIN, Udyam, CIN, MSME/Startup flags) | `1:1` -> `bidders` |
| **Bidder Twin** | `bidder_registrations` | Statutory registrations (GST, Udyam, NSIC, EPFO, ESIC, BIS, OEM) with expiry | `N:1` -> `bidder_profiles` |
| **Bidder Twin** | `bidder_financials` | Annual turnover, net worth, profit per financial year | `N:1` -> `bidder_profiles`, unique `(bidder_profile_id, financial_year)` |
| **Tender** | `tenders` | Master tender metadata (ref no, title, procuring org, status) | `N:1` -> `organizations`, `1:N` -> `tender_versions` |
| **Tender** | `tender_versions` | Versioned tender PDFs & corrigenda with submission deadlines | `N:1` -> `tenders`, unique `(tender_id, version_number)` |
| **Tender** | `tender_requirements` | Structured requirements extracted from clauses + human review status | `N:1` -> `tender_versions` |
| **Tender** | `requirement_review_logs` | Officer edits/approvals/rejections on extracted requirements | `N:1` -> `tender_requirements`, `N:1` -> `users` |
| **Documents** | `documents` | Logical document entry owned by a bidder or tender | `N:1` -> `organizations` |
| **Documents** | `document_versions` | Immutable file uploads (UUID storage path, SHA-256, MIME, OCR stats) | `N:1` -> `documents`, unique `(document_id, version_number)` |
| **Documents** | `extracted_document_fields` | Structured fields extracted from a document version with page & confidence | `N:1` -> `document_versions` |
| **Verification** | `verification_cases` | Evaluation case (Official or `SIMULATION`) pairing a `tender_version` + `bidder` | `N:1` -> `tender_versions`, `N:1` -> `bidders` |
| **Verification** | `case_documents` | Links specific `document_versions` to a `verification_case` (supports reuse tracking) | `M:N` between `verification_cases` and `document_versions` |
| **Compliance** | `compliance_rule_definitions` | Registry of versioned deterministic Java rules & default weights | Referenced by `verification_results` |
| **Compliance** | `verification_results` | Per-requirement rule execution result, 8 statuses, 6 confidence dimensions | `N:1` -> `verification_cases`, `N:1` -> `tender_requirements` |
| **Cross-Doc** | `cross_document_checks` | Pairwise normalized field comparisons (`EXACT_MATCH` .. `MATERIAL_INCONSISTENCY`) | `N:1` -> `verification_cases` |
| **Lineage** | `evidence_lineage_links` | Explicit clause -> requirement -> rule -> doc -> field -> result -> risk graph edges | `N:1` -> `verification_cases` |
| **Risk & Gaps** | `risk_assessments` | 10-category risk findings (`LOW`..`CRITICAL`) with evidence pointers | `N:1` -> `verification_cases` |
| **Risk & Gaps** | `recommendations` | Actionable recommendations for officers and bidders | `N:1` -> `verification_cases` |
| **Risk & Gaps** | `gap_closure_items` | Guided remediation tracker (what is missing, where to obtain, deadline, status) | `N:1` -> `verification_cases` |
| **Review** | `clarification_requests` | Formal officer-to-bidder clarification workflow | `N:1` -> `verification_cases` |
| **Review** | `officer_comments` | Contextual officer/analyst review notes | `N:1` -> `verification_cases` |
| **Review** | `human_decisions` | Final decisions and finding overrides (mandatory reason) | `N:1` -> `verification_cases`, `N:1` -> `users` |
| **Integrations** | `integration_configs` | Registry of 14 verification providers (`DEMO_SIMULATED`, `DISABLED`, `LIVE_CONFIGURED`) | `1:N` -> `integration_logs` |
| **Integrations** | `integration_logs` | Execution trace, latency, status label (`DEMO_SIMULATED`, `UNAVAILABLE`, etc.) | `N:1` -> `integration_configs`, optional `case_id` |
| **Audit** | `audit_events` | Append-only SHA-256 hash-chained audit trail | `sequence_num` ordered chain |
| **Reporting** | `reports` | Generated OpenPDF report metadata & secure vault path | `N:1` -> `verification_cases` |
| **Analytics** | `verification_roi_metrics` | Manual baseline vs. measured assisted verification durations | `N:1` -> `verification_cases` |

---

## 3. Data Isolation Strategy

1. Every bidder-owned resource (`bidders`, `bidder_profiles`, `documents`, `document_versions`, and `SIMULATION` `verification_cases`) belongs to an `organization_id`.
2. Users with the `BIDDER` role are strictly bound to their `user.organization_id`.
3. Service-layer guard (`AccessGuardService.assertCanAccessOrganization(orgId)`) runs **inside every read, download, simulation, and update service method**—never relying on UI route hiding alone.
4. `PROCUREMENT_OFFICER`, `VERIFICATION_ANALYST`, and `AUDITOR` have read access across tenders and submitted verification cases (excluding private `BIDDER` draft simulations until submitted).

---

## 4. Migration Strategy

- Flyway runs automatically on Spring Boot startup before JPA entity validation.
- Migrations are **append-only**: once `V1__core_schema.sql` and `V2__seed_reference_data.sql` are applied to a shared DB, future changes must be added as `V3__...sql`, `V4__...sql`—never editing already-applied migration checksums.
- Testcontainers integration tests will run the full Flyway migration chain against an ephemeral PostgreSQL 16 `pgvector` container in CI/local tests.
