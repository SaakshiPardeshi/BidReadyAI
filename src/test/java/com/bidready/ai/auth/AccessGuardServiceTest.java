package com.bidready.ai.auth;

import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.security.AccessGuardService;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Unit tests verifying multi-tenant bidder data isolation in AccessGuardService.
 */
class AccessGuardServiceTest {

    private final AccessGuardService guard = new AccessGuardService();

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void bidderCanAccessOwnOrganizationAndIsBlockedFromOtherBidderOrg() {
        UUID ownOrg = UUID.randomUUID();
        UUID otherOrg = UUID.randomUUID();
        authenticateAs(ownOrg, RoleName.BIDDER);

        assertDoesNotThrow(() -> guard.assertCanAccessOrganization(ownOrg));
        assertThrows(AccessDeniedException.class, () -> guard.assertCanAccessOrganization(otherOrg));
        assertThrows(AccessDeniedException.class, () -> guard.assertCanModifyBidderOrganization(otherOrg));
    }

    @Test
    void procurementOfficerCanReadAnyOrgButCannotMutateBidderVaultDirectly() {
        UUID officerOrg = UUID.randomUUID();
        UUID bidderOrg = UUID.randomUUID();
        authenticateAs(officerOrg, RoleName.PROCUREMENT_OFFICER);

        assertDoesNotThrow(() -> guard.assertCanAccessOrganization(bidderOrg));
        assertThrows(AccessDeniedException.class, () -> guard.assertCanModifyBidderOrganization(bidderOrg));
    }

    @Test
    void unauthenticatedCallerIsRejected() {
        SecurityContextHolder.clearContext();
        assertThrows(AccessDeniedException.class, () -> guard.assertCanAccessOrganization(UUID.randomUUID()));
    }

    private void authenticateAs(UUID orgId, RoleName role) {
        BidReadyUserPrincipal principal = new BidReadyUserPrincipal(
                UUID.randomUUID(), orgId, "Test Org", "user@test.local", "Test User",
                "hash", true, true, Set.of(role));
        var auth = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
    }
}
