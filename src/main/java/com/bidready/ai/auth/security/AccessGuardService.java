package com.bidready.ai.auth.security;

import com.bidready.ai.auth.domain.RoleName;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

/**
 * Centralized backend authorization and multi-tenant bidder isolation policy.
 * Never rely on hiding UI components alone; every sensitive service method invokes this guard.
 */
@Service
public class AccessGuardService {

    public Optional<BidReadyUserPrincipal> getCurrentPrincipal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof BidReadyUserPrincipal principal) {
            return Optional.of(principal);
        }
        return Optional.empty();
    }

    public BidReadyUserPrincipal requireCurrentPrincipal() {
        return getCurrentPrincipal()
                .orElseThrow(() -> new AccessDeniedException("Authentication is required."));
    }

    /**
     * Enforces tenant data isolation:
     * - PROCUREMENT_OFFICER, VERIFICATION_ANALYST, AUDITOR, and SYSTEM_ADMIN can inspect authorized cases/orgs.
     * - BIDDER users can strictly access ONLY their own organizationId.
     */
    public void assertCanAccessOrganization(UUID targetOrganizationId) {
        BidReadyUserPrincipal principal = requireCurrentPrincipal();
        if (isPrivilegedEvaluatorOrAdmin(principal)) {
            return;
        }
        if (!principal.getOrganizationId().equals(targetOrganizationId)) {
            throw new AccessDeniedException("Cross-organization access is denied.");
        }
    }

    /**
     * Strict write guard: only members of the bidder's organization (or admin) may mutate bidder vault docs/profiles.
     */
    public void assertCanModifyBidderOrganization(UUID targetOrganizationId) {
        BidReadyUserPrincipal principal = requireCurrentPrincipal();
        if (principal.hasRole(RoleName.SYSTEM_ADMIN)) {
            return;
        }
        if (principal.hasRole(RoleName.BIDDER) && principal.getOrganizationId().equals(targetOrganizationId)) {
            return;
        }
        throw new AccessDeniedException("You are not authorized to modify this bidder organization's resources.");
    }

    public boolean isPrivilegedEvaluatorOrAdmin(BidReadyUserPrincipal principal) {
        return principal.hasRole(RoleName.SYSTEM_ADMIN)
                || principal.hasRole(RoleName.PROCUREMENT_OFFICER)
                || principal.hasRole(RoleName.VERIFICATION_ANALYST)
                || principal.hasRole(RoleName.AUDITOR);
    }
}
