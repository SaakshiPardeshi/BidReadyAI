package com.bidready.ai.auth.domain;

/**
 * Fixed organizational classifications matching PostgreSQL CHECK constraint on organizations.org_type.
 */
public enum OrganizationType {
    PROCURING_ENTITY,
    BIDDER_ORG,
    AUDIT_BODY,
    PLATFORM_ADMIN
}
