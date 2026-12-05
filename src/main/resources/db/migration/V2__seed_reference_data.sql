-- =============================================================================
-- BidReady AI — Flyway Migration V2: Reference Roles, Rules & Integration Registry
-- =============================================================================

INSERT INTO roles (name, description) VALUES
    ('SYSTEM_ADMIN', 'Manage users, roles, system configuration, rules, and integration registry'),
    ('PROCUREMENT_OFFICER', 'Create tenders, review requirements, manage cases, override findings, record final decisions'),
    ('VERIFICATION_ANALYST', 'Inspect documents, extracted fields, cross-document discrepancies, and verification checks'),
    ('BIDDER', 'Manage own Digital Twin profile, upload documents, run readiness simulations, close gaps'),
    ('AUDITOR', 'Read-only access to cases, evidence lineage, decisions, and audit integrity verification')
ON CONFLICT (name) DO NOTHING;

INSERT INTO compliance_rule_definitions (rule_code, rule_version, name, description, category, default_weight) VALUES
    ('RULE_DOC_PRESENCE',        '1.0', 'Mandatory Document Presence', 'Verifies required evidence document exists in case', 'DOCUMENTATION', 2.00),
    ('RULE_EXPIRY_FRESHNESS',    '1.0', 'Document Expiry & Freshness', 'Verifies document is valid on submission deadline', 'EXPIRY', 2.00),
    ('RULE_STATUTORY_ID_FORMAT', '1.0', 'Statutory ID Format Validation', 'Validates PAN, GSTIN, and Udyam structural format', 'STATUTORY', 2.00),
    ('RULE_TURNOVER_THRESHOLD',  '1.0', 'Average Annual Turnover Check', 'Compares bidder turnover across required FYs against tender threshold', 'FINANCIAL', 3.00),
    ('RULE_EXPERIENCE_WORK_ORDER','1.0','Prior Experience & Work Order Check', 'Evaluates prior completed project value and duration', 'EXPERIENCE', 3.00),
    ('RULE_MII_LOCAL_CONTENT',   '1.0', 'Make in India Local Content', 'Checks local content percentage against Class-I/Class-II threshold', 'LOCAL_CONTENT', 2.00),
    ('RULE_OEM_AUTHORIZATION',   '1.0', 'OEM Authorization Check', 'Checks tender-specific OEM authorization letter validity', 'OEM_AUTHORIZATION', 2.00),
    ('RULE_CROSS_DOC_IDENTITY',  '1.0', 'Cross-Document Identity Consistency', 'Ensures PAN, GSTIN, and Legal Name have no material inconsistencies', 'STATUTORY', 3.00)
ON CONFLICT (rule_code, rule_version) DO NOTHING;

INSERT INTO integration_configs (provider_code, display_name, mode, timeout_ms, max_retries, rate_limit_rpm) VALUES
    ('GEM',         'Government e-Marketplace (GeM)',               'DEMO_SIMULATED', 5000, 2, 30),
    ('UDYAM',       'MSME Udyam Registration Verification',         'DEMO_SIMULATED', 5000, 2, 60),
    ('GSTN',        'GSTN Taxpayer Verification',                   'DEMO_SIMULATED', 5000, 2, 60),
    ('PAN',         'PAN / Income Tax Verification',                'DEMO_SIMULATED', 5000, 2, 60),
    ('MCA21',       'MCA21 Corporate Registry (CIN/DIN)',           'DEMO_SIMULATED', 5000, 2, 30),
    ('DPIIT',       'Startup India / DPIIT Recognition',            'DEMO_SIMULATED', 5000, 2, 30),
    ('NSIC',        'NSIC Registration Registry',                   'DEMO_SIMULATED', 5000, 2, 30),
    ('EPFO',        'EPFO Establishment Compliance',                'DEMO_SIMULATED', 5000, 2, 30),
    ('ESIC',        'ESIC Employer Compliance',                     'DEMO_SIMULATED', 5000, 2, 30),
    ('DIGILOCKER',  'DigiLocker Consent Document Pull',             'DEMO_SIMULATED', 6000, 2, 30),
    ('BIS',         'Bureau of Indian Standards (BIS) License',     'DEMO_SIMULATED', 5000, 2, 30),
    ('OEM',         'OEM Authorization Verification',               'DEMO_SIMULATED', 5000, 1, 30),
    ('MII',         'Make in India Local Content Declaration Check','DEMO_SIMULATED', 5000, 1, 30),
    ('DEBARMENT',   'Blacklisting / Debarment Registry Check',      'DEMO_SIMULATED', 5000, 2, 30)
ON CONFLICT (provider_code) DO NOTHING;
