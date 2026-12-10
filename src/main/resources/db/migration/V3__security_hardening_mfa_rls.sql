-- =============================================================================
-- BidReady AI — Flyway Migration V3: TOTP MFA Columns & PostgreSQL Row-Level Security
-- =============================================================================

ALTER TABLE users
    ADD COLUMN IF NOT EXISTS mfa_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS mfa_secret  VARCHAR(128);

-- Enable and force PostgreSQL Row-Level Security on core tenant-owned tables.
-- Privileged platform roles & system seeders set bidready.bypass_rls = 'true' (default);
-- BIDDER transactions bind bidready.bypass_rls = 'false' and bidready.current_org_id = <orgId>.

ALTER TABLE bidders ENABLE ROW LEVEL SECURITY;
ALTER TABLE bidders FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_bidders ON bidders;
CREATE POLICY tenant_isolation_bidders ON bidders
    USING (
        COALESCE(NULLIF(current_setting('bidready.bypass_rls', true), ''), 'true') = 'true'
        OR organization_id::text = current_setting('bidready.current_org_id', true)
    );

ALTER TABLE bidder_profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE bidder_profiles FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_bidder_profiles ON bidder_profiles;
CREATE POLICY tenant_isolation_bidder_profiles ON bidder_profiles
    USING (
        COALESCE(NULLIF(current_setting('bidready.bypass_rls', true), ''), 'true') = 'true'
        OR EXISTS (
            SELECT 1 FROM bidders b
            WHERE b.id = bidder_profiles.bidder_id
              AND b.organization_id::text = current_setting('bidready.current_org_id', true)
        )
    );

ALTER TABLE documents ENABLE ROW LEVEL SECURITY;
ALTER TABLE documents FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_documents ON documents;
CREATE POLICY tenant_isolation_documents ON documents
    USING (
        COALESCE(NULLIF(current_setting('bidready.bypass_rls', true), ''), 'true') = 'true'
        OR owner_scope = 'TENDER_DOC'
        OR organization_id::text = current_setting('bidready.current_org_id', true)
    );

ALTER TABLE verification_cases ENABLE ROW LEVEL SECURITY;
ALTER TABLE verification_cases FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_verification_cases ON verification_cases;
CREATE POLICY tenant_isolation_verification_cases ON verification_cases
    USING (
        COALESCE(NULLIF(current_setting('bidready.bypass_rls', true), ''), 'true') = 'true'
        OR EXISTS (
            SELECT 1 FROM bidders b
            WHERE b.id = verification_cases.bidder_id
              AND b.organization_id::text = current_setting('bidready.current_org_id', true)
        )
    );
