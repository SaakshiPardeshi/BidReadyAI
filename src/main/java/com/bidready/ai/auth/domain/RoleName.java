package com.bidready.ai.auth.domain;

/**
 * Fixed 5-role RBAC model matching Flyway V1 & V2 roles table.
 */
public enum RoleName {
    SYSTEM_ADMIN,
    PROCUREMENT_OFFICER,
    VERIFICATION_ANALYST,
    BIDDER,
    AUDITOR;

    public String asAuthority() {
        return "ROLE_" + name();
    }
}
