-- =============================================================================
-- BidReady AI — Flyway Migration V1: Core Relational Schema
-- Target: PostgreSQL 16 (+ pgvector extension)
-- =============================================================================

CREATE EXTENSION IF NOT EXISTS pgcrypto;
CREATE EXTENSION IF NOT EXISTS vector;

-- -----------------------------------------------------------------------------
-- 1. IDENTITY, ACCESS CONTROL & ORGANIZATIONS
-- -----------------------------------------------------------------------------

CREATE TABLE organizations (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name                VARCHAR(255) NOT NULL,
    org_type            VARCHAR(40)  NOT NULL CHECK (org_type IN ('PROCURING_ENTITY', 'BIDDER_ORG', 'AUDIT_BODY', 'PLATFORM_ADMIN')),
    registration_number VARCHAR(100),
    is_active           BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE roles (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name        VARCHAR(50)  NOT NULL UNIQUE CHECK (name IN ('SYSTEM_ADMIN', 'PROCUREMENT_OFFICER', 'VERIFICATION_ANALYST', 'BIDDER', 'AUDITOR')),
    description VARCHAR(255) NOT NULL
);

CREATE TABLE users (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID         NOT NULL REFERENCES organizations(id),
    email           VARCHAR(255) NOT NULL UNIQUE,
    full_name       VARCHAR(150) NOT NULL,
    password_hash   VARCHAR(255) NOT NULL,
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
    failed_attempts INT          NOT NULL DEFAULT 0,
    locked_until    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_users_org ON users(organization_id);

CREATE TABLE user_roles (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role_id UUID NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, role_id)
);

-- -----------------------------------------------------------------------------
-- 2. BIDDER COMPLIANCE DIGITAL TWIN
-- -----------------------------------------------------------------------------

CREATE TABLE bidders (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID         NOT NULL UNIQUE REFERENCES organizations(id),
    legal_name      VARCHAR(255) NOT NULL,
    trade_name      VARCHAR(255),
    bidder_type     VARCHAR(50)  NOT NULL CHECK (bidder_type IN ('MSE_MICRO', 'MSE_SMALL', 'MEDIUM', 'STARTUP_DPIIT', 'LARGE_ENTERPRISE', 'OEM', 'AUTHORIZED_RESELLER')),
    status          VARCHAR(30)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE', 'SUSPENDED')),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE bidder_profiles (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    bidder_id            UUID         NOT NULL UNIQUE REFERENCES bidders(id) ON DELETE CASCADE,
    pan_normalized       VARCHAR(10),
    gstin_normalized     VARCHAR(15),
    udyam_number         VARCHAR(30),
    cin_number           VARCHAR(25),
    dpiit_number         VARCHAR(50),
    registered_address   TEXT,
    state_code           VARCHAR(10),
    is_mse               BOOLEAN      NOT NULL DEFAULT FALSE,
    is_startup           BOOLEAN      NOT NULL DEFAULT FALSE,
    is_mii_local_vendor  BOOLEAN      NOT NULL DEFAULT FALSE,
    local_content_pct    NUMERIC(5,2) CHECK (local_content_pct IS NULL OR (local_content_pct >= 0 AND local_content_pct <= 100)),
    years_in_operation   INT          CHECK (years_in_operation IS NULL OR years_in_operation >= 0),
    debarment_declared   BOOLEAN      NOT NULL DEFAULT FALSE,
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX idx_bidder_profiles_pan ON bidder_profiles(pan_normalized) WHERE pan_normalized IS NOT NULL;

CREATE TABLE bidder_registrations (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    bidder_profile_id  UUID         NOT NULL REFERENCES bidder_profiles(id) ON DELETE CASCADE,
    registration_type  VARCHAR(50)  NOT NULL,
    registration_num   VARCHAR(100) NOT NULL,
    issuing_authority  VARCHAR(150),
    issue_date         DATE,
    expiry_date        DATE,
    verification_label VARCHAR(30)  NOT NULL DEFAULT 'MANUAL_VERIFICATION'
        CHECK (verification_label IN ('LIVE_VERIFIED', 'DEMO_SIMULATED', 'MANUAL_VERIFICATION', 'UNAVAILABLE', 'NOT_INTEGRATED', 'NEEDS_REVIEW')),
    source_document_id UUID,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_bidder_reg_profile_expiry ON bidder_registrations(bidder_profile_id, expiry_date);

CREATE TABLE bidder_financials (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    bidder_profile_id   UUID           NOT NULL REFERENCES bidder_profiles(id) ON DELETE CASCADE,
    financial_year      VARCHAR(9)     NOT NULL, -- Format: 2024-2025
    annual_turnover_inr NUMERIC(19,2)  NOT NULL CHECK (annual_turnover_inr >= 0),
    net_worth_inr       NUMERIC(19,2),
    audited             BOOLEAN        NOT NULL DEFAULT FALSE,
    ca_certified        BOOLEAN        NOT NULL DEFAULT FALSE,
    source_document_id  UUID,
    created_at          TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    UNIQUE (bidder_profile_id, financial_year)
);

-- -----------------------------------------------------------------------------
-- 3. TENDERS, VERSIONS & EXTRACTED REQUIREMENTS
-- -----------------------------------------------------------------------------

CREATE TABLE tenders (
    id                     UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    procuring_org_id       UUID         NOT NULL REFERENCES organizations(id),
    tender_reference_no    VARCHAR(100) NOT NULL UNIQUE,
    title                  VARCHAR(350) NOT NULL,
    department_name        VARCHAR(200),
    procurement_category   VARCHAR(50)  NOT NULL CHECK (procurement_category IN ('GOODS', 'SERVICES', 'WORKS', 'TURNKEY_IT')),
    estimated_value_inr    NUMERIC(19,2),
    status                 VARCHAR(30)  NOT NULL DEFAULT 'DRAFT'
        CHECK (status IN ('DRAFT', 'ANALYZING', 'REQUIREMENTS_REVIEW', 'PUBLISHED', 'CLOSED', 'ARCHIVED')),
    created_by             UUID         NOT NULL REFERENCES users(id),
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at             TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE tender_versions (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tender_id           UUID         NOT NULL REFERENCES tenders(id) ON DELETE CASCADE,
    version_number      INT          NOT NULL CHECK (version_number >= 1),
    submission_deadline TIMESTAMPTZ,
    mse_exemption_allowed BOOLEAN    NOT NULL DEFAULT FALSE,
    startup_exemption_allowed BOOLEAN NOT NULL DEFAULT FALSE,
    mii_preference_applicable BOOLEAN NOT NULL DEFAULT FALSE,
    source_document_id  UUID,
    change_summary      TEXT,
    is_active           BOOLEAN      NOT NULL DEFAULT TRUE,
    created_by          UUID         NOT NULL REFERENCES users(id),
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    UNIQUE (tender_id, version_number)
);

CREATE TABLE tender_requirements (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tender_version_id     UUID         NOT NULL REFERENCES tender_versions(id) ON DELETE CASCADE,
    requirement_code      VARCHAR(40)  NOT NULL,
    title                 VARCHAR(255) NOT NULL,
    description           TEXT         NOT NULL,
    original_clause       TEXT         NOT NULL,
    clause_reference      VARCHAR(100),
    page_number           INT          CHECK (page_number IS NULL OR page_number >= 1),
    category              VARCHAR(40)  NOT NULL
        CHECK (category IN ('STATUTORY', 'FINANCIAL', 'EXPERIENCE', 'TECHNICAL', 'OEM_AUTHORIZATION', 'LOCAL_CONTENT', 'DECLARATION', 'ELIGIBILITY', 'OTHER')),
    criticality           VARCHAR(30)  NOT NULL
        CHECK (criticality IN ('CRITICAL_MANDATORY', 'MANDATORY', 'OPTIONAL_SCORED')),
    rule_code             VARCHAR(60),
    threshold_numeric     NUMERIC(19,2),
    threshold_unit        VARCHAR(40),
    required_doc_type     VARCHAR(60),
    applicable_bidder_type VARCHAR(60) DEFAULT 'ALL',
    validity_days_min     INT,
    extraction_source     VARCHAR(20)  NOT NULL DEFAULT 'AI_EXTRACTED' CHECK (extraction_source IN ('AI_EXTRACTED', 'MANUAL_ADDED')),
    extraction_confidence NUMERIC(5,4) CHECK (extraction_confidence IS NULL OR (extraction_confidence >= 0 AND extraction_confidence <= 1)),
    review_status         VARCHAR(30)  NOT NULL DEFAULT 'PENDING_REVIEW'
        CHECK (review_status IN ('PENDING_REVIEW', 'APPROVED', 'EDITED_APPROVED', 'REJECTED')),
    reviewed_by           UUID         REFERENCES users(id),
    reviewed_at           TIMESTAMPTZ,
    review_comment        TEXT,
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    UNIQUE (tender_version_id, requirement_code)
);

CREATE INDEX idx_tender_req_version_status ON tender_requirements(tender_version_id, review_status);

CREATE TABLE requirement_review_logs (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    requirement_id  UUID        NOT NULL REFERENCES tender_requirements(id) ON DELETE CASCADE,
    reviewer_id     UUID        NOT NULL REFERENCES users(id),
    action          VARCHAR(30) NOT NULL CHECK (action IN ('APPROVED', 'EDITED', 'REJECTED', 'MANUALLY_ADDED')),
    previous_json   JSONB,
    updated_json    JSONB,
    comment         TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- -----------------------------------------------------------------------------
-- 4. SECURE DOCUMENT VAULT, OCR & AI FIELD EXTRACTION
-- -----------------------------------------------------------------------------

CREATE TABLE documents (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id  UUID         NOT NULL REFERENCES organizations(id),
    owner_scope      VARCHAR(20)  NOT NULL CHECK (owner_scope IN ('BIDDER_VAULT', 'TENDER_DOC', 'REPORT_ARTIFACT')),
    document_type    VARCHAR(60)  NOT NULL,
    title            VARCHAR(255) NOT NULL,
    current_version  INT          NOT NULL DEFAULT 1,
    is_archived      BOOLEAN      NOT NULL DEFAULT FALSE,
    uploaded_by      UUID         NOT NULL REFERENCES users(id),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_documents_org_type ON documents(organization_id, document_type);

CREATE TABLE document_versions (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    document_id         UUID         NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    version_number      INT          NOT NULL CHECK (version_number >= 1),
    original_filename   VARCHAR(255) NOT NULL,
    storage_key         VARCHAR(500) NOT NULL UNIQUE,
    mime_type           VARCHAR(100) NOT NULL,
    file_size_bytes     BIGINT       NOT NULL CHECK (file_size_bytes > 0),
    sha256_hash         VARCHAR(64)  NOT NULL,
    page_count          INT,
    extraction_method   VARCHAR(30)  CHECK (extraction_method IN ('PDFBOX_NATIVE', 'TESS4J_OCR', 'HYBRID', 'FAILED', 'PENDING')),
    ocr_confidence      NUMERIC(5,4) CHECK (ocr_confidence IS NULL OR (ocr_confidence >= 0 AND ocr_confidence <= 1)),
    processing_status   VARCHAR(35)  NOT NULL DEFAULT 'UPLOADED'
        CHECK (processing_status IN ('UPLOADED', 'TEXT_EXTRACTED', 'FIELDS_EXTRACTED', 'CORRUPTED_OR_UNREADABLE', 'QUARANTINED')),
    extracted_full_text TEXT,
    issue_date          DATE,
    expiry_date         DATE,
    financial_year      VARCHAR(9),
    uploaded_by         UUID         NOT NULL REFERENCES users(id),
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    UNIQUE (document_id, version_number)
);

CREATE INDEX idx_doc_versions_expiry ON document_versions(expiry_date);
CREATE INDEX idx_doc_versions_sha256 ON document_versions(sha256_hash);

CREATE TABLE extracted_document_fields (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    document_version_id UUID         NOT NULL REFERENCES document_versions(id) ON DELETE CASCADE,
    field_key           VARCHAR(80)  NOT NULL,
    field_value         TEXT,
    normalized_value    TEXT,
    page_number         INT,
    source_snippet      TEXT,
    extraction_method   VARCHAR(30)  NOT NULL CHECK (extraction_method IN ('AI_STRUCTURED', 'REGEX_DETERMINISTIC', 'OCR_AI', 'MANUAL_ENTRY')),
    confidence          NUMERIC(5,4) CHECK (confidence IS NULL OR (confidence >= 0 AND confidence <= 1)),
    verification_status VARCHAR(30)  NOT NULL DEFAULT 'UNVERIFIED'
        CHECK (verification_status IN ('UNVERIFIED', 'HUMAN_CONFIRMED', 'HUMAN_CORRECTED', 'SYSTEM_CROSS_CHECKED', 'DISPUTED')),
    extracted_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_extracted_fields_doc_key ON extracted_document_fields(document_version_id, field_key);

-- -----------------------------------------------------------------------------
-- 5. VERIFICATION CASES, RULES ENGINE & RESULTS
-- -----------------------------------------------------------------------------

CREATE TABLE compliance_rule_definitions (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    rule_code       VARCHAR(60)  NOT NULL,
    rule_version    VARCHAR(20)  NOT NULL,
    name            VARCHAR(150) NOT NULL,
    description     TEXT         NOT NULL,
    category        VARCHAR(40)  NOT NULL,
    default_weight  NUMERIC(5,2) NOT NULL DEFAULT 1.00,
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    UNIQUE (rule_code, rule_version)
);

CREATE TABLE verification_cases (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    case_code           VARCHAR(50)  NOT NULL UNIQUE,
    tender_version_id   UUID         NOT NULL REFERENCES tender_versions(id),
    bidder_id           UUID         NOT NULL REFERENCES bidders(id),
    case_mode           VARCHAR(20)  NOT NULL DEFAULT 'OFFICIAL' CHECK (case_mode IN ('OFFICIAL', 'SIMULATION')),
    status              VARCHAR(35)  NOT NULL DEFAULT 'DRAFT'
        CHECK (status IN ('DRAFT', 'DOCUMENTS_COLLECTED', 'PROCESSING', 'REVIEW_REQUIRED', 'CLARIFICATION_REQUESTED', 'READY_FOR_DECISION', 'APPROVED_ELIGIBLE', 'CONDITIONALLY_ELIGIBLE', 'REJECTED_NON_COMPLIANT', 'ARCHIVED')),
    overall_score       NUMERIC(5,2) CHECK (overall_score IS NULL OR (overall_score >= 0 AND overall_score <= 100)),
    score_breakdown     JSONB,
    has_critical_blocker BOOLEAN     NOT NULL DEFAULT FALSE,
    overall_risk_level  VARCHAR(20)  CHECK (overall_risk_level IN ('LOW', 'MODERATE', 'HIGH', 'CRITICAL')),
    assigned_analyst_id UUID         REFERENCES users(id),
    assigned_officer_id UUID         REFERENCES users(id),
    last_evaluated_at   TIMESTAMPTZ,
    created_by          UUID         NOT NULL REFERENCES users(id),
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_cases_bidder_mode ON verification_cases(bidder_id, case_mode);
CREATE INDEX idx_cases_tender_status ON verification_cases(tender_version_id, status);

CREATE TABLE case_documents (
    case_id             UUID NOT NULL REFERENCES verification_cases(id) ON DELETE CASCADE,
    document_version_id UUID NOT NULL REFERENCES document_versions(id),
    reused_from_vault   BOOLEAN     NOT NULL DEFAULT FALSE,
    reuse_check_status  VARCHAR(30) NOT NULL DEFAULT 'VALID_FOR_TENDER'
        CHECK (reuse_check_status IN ('VALID_FOR_TENDER', 'EXPIRED', 'OUTDATED_FY', 'SCOPE_MISMATCH', 'NEEDS_FRESH_UPLOAD')),
    linked_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (case_id, document_version_id)
);

CREATE TABLE verification_results (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    case_id                 UUID         NOT NULL REFERENCES verification_cases(id) ON DELETE CASCADE,
    requirement_id          UUID         NOT NULL REFERENCES tender_requirements(id),
    rule_code               VARCHAR(60),
    rule_version            VARCHAR(20),
    status                  VARCHAR(30)  NOT NULL
        CHECK (status IN ('VERIFIED_COMPLIANT', 'VERIFIED_NON_COMPLIANT', 'PARTIALLY_COMPLIANT', 'MISSING_EVIDENCE', 'NEEDS_MANUAL_REVIEW', 'NOT_APPLICABLE', 'UNVERIFIABLE', 'VERIFICATION_PENDING')),
    verification_label      VARCHAR(30)  NOT NULL DEFAULT 'MANUAL_VERIFICATION'
        CHECK (verification_label IN ('LIVE_VERIFIED', 'DEMO_SIMULATED', 'MANUAL_VERIFICATION', 'UNAVAILABLE', 'NOT_INTEGRATED', 'NEEDS_REVIEW')),
    explanation             TEXT         NOT NULL,
    calculation_details     JSONB,
    evidence_refs           JSONB,
    confidence_breakdown    JSONB,
    requires_human_review   BOOLEAN      NOT NULL DEFAULT FALSE,
    is_overridden           BOOLEAN      NOT NULL DEFAULT FALSE,
    priority_score          INT          NOT NULL DEFAULT 50,
    evaluated_at            TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    UNIQUE (case_id, requirement_id)
);

CREATE TABLE cross_document_checks (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    case_id           UUID        NOT NULL REFERENCES verification_cases(id) ON DELETE CASCADE,
    check_code        VARCHAR(60) NOT NULL,
    field_name        VARCHAR(80) NOT NULL,
    left_doc_ver_id   UUID        REFERENCES document_versions(id),
    left_value        TEXT,
    right_doc_ver_id  UUID        REFERENCES document_versions(id),
    right_value       TEXT,
    match_status      VARCHAR(30) NOT NULL
        CHECK (match_status IN ('EXACT_MATCH', 'FORMATTING_DIFFERENCE', 'MINOR_INCONSISTENCY', 'MATERIAL_INCONSISTENCY', 'MISSING', 'UNABLE_TO_VERIFY', 'NEEDS_REVIEW')),
    explanation       TEXT        NOT NULL,
    resolved_by_human BOOLEAN     NOT NULL DEFAULT FALSE,
    checked_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE evidence_lineage_links (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    case_id             UUID         NOT NULL REFERENCES verification_cases(id) ON DELETE CASCADE,
    requirement_id      UUID         REFERENCES tender_requirements(id),
    result_id           UUID         REFERENCES verification_results(id) ON DELETE CASCADE,
    document_version_id UUID         REFERENCES document_versions(id),
    extracted_field_id  UUID         REFERENCES extracted_document_fields(id),
    source_label        VARCHAR(30)  NOT NULL,
    rule_code           VARCHAR(60),
    summary_note        TEXT,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

-- -----------------------------------------------------------------------------
-- 6. RISK, RECOMMENDATIONS, GAP CLOSURE & OFFICER REVIEW
-- -----------------------------------------------------------------------------

CREATE TABLE risk_assessments (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    case_id             UUID         NOT NULL REFERENCES verification_cases(id) ON DELETE CASCADE,
    requirement_id      UUID         REFERENCES tender_requirements(id),
    document_version_id UUID         REFERENCES document_versions(id),
    risk_category       VARCHAR(40)  NOT NULL
        CHECK (risk_category IN ('ELIGIBILITY', 'FINANCIAL', 'STATUTORY', 'TECHNICAL', 'DOCUMENTATION', 'IDENTITY', 'EXPIRY', 'CROSS_DOCUMENT_INCONSISTENCY', 'EXTERNAL_VERIFICATION', 'TENDER_SPECIFIC')),
    severity            VARCHAR(20)  NOT NULL CHECK (severity IN ('LOW', 'MODERATE', 'HIGH', 'CRITICAL')),
    risk_points         INT          NOT NULL DEFAULT 0 CHECK (risk_points >= 0 AND risk_points <= 100),
    reason              TEXT         NOT NULL,
    business_impact     TEXT,
    recommended_action  TEXT,
    review_status       VARCHAR(30)  NOT NULL DEFAULT 'OPEN' CHECK (review_status IN ('OPEN', 'ACKNOWLEDGED', 'MITIGATED', 'ACCEPTED')),
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE recommendations (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    case_id          UUID        NOT NULL REFERENCES verification_cases(id) ON DELETE CASCADE,
    requirement_id   UUID        REFERENCES tender_requirements(id),
    problem_summary  TEXT        NOT NULL,
    action_text      TEXT        NOT NULL,
    priority         VARCHAR(20) NOT NULL CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    explanation      TEXT,
    owner_role       VARCHAR(40),
    due_date         DATE,
    progress_status  VARCHAR(25) NOT NULL DEFAULT 'PENDING' CHECK (progress_status IN ('PENDING', 'IN_PROGRESS', 'COMPLETED', 'DISMISSED')),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE gap_closure_items (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    case_id              UUID         NOT NULL REFERENCES verification_cases(id) ON DELETE CASCADE,
    requirement_id       UUID         REFERENCES tender_requirements(id),
    missing_or_weak_item VARCHAR(255) NOT NULL,
    clause_reference     VARCHAR(100),
    why_required         TEXT         NOT NULL,
    action_required      TEXT         NOT NULL,
    where_to_obtain      VARCHAR(255),
    priority             VARCHAR(20)  NOT NULL CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    deadline             TIMESTAMPTZ,
    progress_status      VARCHAR(25)  NOT NULL DEFAULT 'OPEN' CHECK (progress_status IN ('OPEN', 'IN_PROGRESS', 'EVIDENCE_UPLOADED', 'CLOSED')),
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE clarification_requests (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    case_id         UUID        NOT NULL REFERENCES verification_cases(id) ON DELETE CASCADE,
    requirement_id  UUID        REFERENCES tender_requirements(id),
    requested_by    UUID        NOT NULL REFERENCES users(id),
    subject         VARCHAR(255) NOT NULL,
    message         TEXT        NOT NULL,
    due_at          TIMESTAMPTZ,
    status          VARCHAR(25) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'BIDDER_RESPONDED', 'CLOSED')),
    bidder_response TEXT,
    responded_at    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE officer_comments (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    case_id        UUID        NOT NULL REFERENCES verification_cases(id) ON DELETE CASCADE,
    requirement_id UUID        REFERENCES tender_requirements(id),
    author_id      UUID        NOT NULL REFERENCES users(id),
    comment_text   TEXT        NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE human_decisions (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    case_id         UUID        NOT NULL REFERENCES verification_cases(id) ON DELETE CASCADE,
    requirement_id  UUID        REFERENCES tender_requirements(id),
    decision_scope  VARCHAR(25) NOT NULL CHECK (decision_scope IN ('REQUIREMENT_OVERRIDE', 'FINAL_CASE_DECISION')),
    previous_status VARCHAR(40),
    new_status      VARCHAR(40) NOT NULL,
    reason          TEXT        NOT NULL,
    decided_by      UUID        NOT NULL REFERENCES users(id),
    decided_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- -----------------------------------------------------------------------------
-- 7. INTEGRATIONS, TAMPER-EVIDENT AUDIT TRAIL, REPORTS & ROI
-- -----------------------------------------------------------------------------

CREATE TABLE integration_configs (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    provider_code    VARCHAR(40)  NOT NULL UNIQUE,
    display_name     VARCHAR(120) NOT NULL,
    mode             VARCHAR(25)  NOT NULL DEFAULT 'DEMO_SIMULATED'
        CHECK (mode IN ('DEMO_SIMULATED', 'DISABLED', 'LIVE_CONFIGURED')),
    endpoint_url     VARCHAR(300),
    timeout_ms       INT          NOT NULL DEFAULT 5000,
    max_retries      INT          NOT NULL DEFAULT 2,
    rate_limit_rpm   INT          NOT NULL DEFAULT 60,
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE integration_logs (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    provider_code      VARCHAR(40)  NOT NULL REFERENCES integration_configs(provider_code),
    case_id            UUID         REFERENCES verification_cases(id),
    request_summary    VARCHAR(255) NOT NULL,
    verification_label VARCHAR(30)  NOT NULL
        CHECK (verification_label IN ('LIVE_VERIFIED', 'DEMO_SIMULATED', 'MANUAL_VERIFICATION', 'UNAVAILABLE', 'NOT_INTEGRATED', 'NEEDS_REVIEW')),
    http_status        INT,
    latency_ms         BIGINT,
    success            BOOLEAN      NOT NULL,
    error_message      TEXT,
    executed_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE audit_events (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    sequence_num      BIGSERIAL    NOT NULL UNIQUE,
    event_timestamp   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    actor_user_id     UUID         REFERENCES users(id),
    actor_role        VARCHAR(50),
    action_type       VARCHAR(60)  NOT NULL,
    entity_type       VARCHAR(60)  NOT NULL,
    entity_id         UUID,
    case_id           UUID,
    before_state_json JSONB,
    after_state_json  JSONB,
    reason            TEXT,
    rule_version      VARCHAR(20),
    document_id       UUID,
    prev_hash         VARCHAR(64)  NOT NULL,
    event_hash        VARCHAR(64)  NOT NULL
);

CREATE INDEX idx_audit_case_time ON audit_events(case_id, event_timestamp);

CREATE TABLE reports (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    case_id           UUID         NOT NULL REFERENCES verification_cases(id) ON DELETE CASCADE,
    report_type       VARCHAR(30)  NOT NULL CHECK (report_type IN ('BIDDER_COMPLIANCE', 'PROCUREMENT_OFFICER', 'AUDIT_REPORT', 'GAP_CLOSURE', 'AUDIT_PACKAGE_ZIP')),
    storage_key       VARCHAR(500) NOT NULL,
    sha256_hash       VARCHAR(64)  NOT NULL,
    generated_by      UUID         NOT NULL REFERENCES users(id),
    generated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE verification_roi_metrics (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    case_id                 UUID         NOT NULL REFERENCES verification_cases(id) ON DELETE CASCADE,
    measurement_type        VARCHAR(30)  NOT NULL CHECK (measurement_type IN ('MEASURED_ASSISTED', 'BASELINE_MANUAL', 'DEMO_SIMULATED')),
    manual_baseline_seconds BIGINT,
    assisted_total_seconds  BIGINT,
    documents_processed     INT          NOT NULL DEFAULT 0,
    requirements_checked    INT          NOT NULL DEFAULT 0,
    cross_checks_run        INT          NOT NULL DEFAULT 0,
    discrepancies_detected  INT          NOT NULL DEFAULT 0,
    manual_interventions    INT          NOT NULL DEFAULT 0,
    recorded_at             TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
