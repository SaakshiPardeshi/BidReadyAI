package com.bidready.ai.auth.security;

import com.bidready.ai.audit.service.AuditEventService;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.server.VaadinServletRequest;
import com.vaadin.flow.server.VaadinServletResponse;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.stream.Collectors;

/**
 * Authenticates Vaadin UI login/registration and dev/demo saved-email logins into Spring Security's
 * HTTP session with rate limiting, TOTP MFA verification, and safe browser localStorage account labels.
 */
@Component
public class VaadinAuthSessionHelper {

    public static final String SAVED_ACCOUNTS_KEY = "bidready_saved_accounts";

    private final AuthenticationManager authenticationManager;
    private final DatabaseUserDetailsService userDetailsService;
    private final AuditEventService auditEventService;
    private final TotpMfaService totpMfaService;
    private final AuthRateLimiterService rateLimiter;
    private final Environment environment;
    private final HttpSessionSecurityContextRepository securityContextRepository =
            new HttpSessionSecurityContextRepository();

    public VaadinAuthSessionHelper(
            AuthenticationManager authenticationManager,
            DatabaseUserDetailsService userDetailsService,
            AuditEventService auditEventService,
            TotpMfaService totpMfaService,
            AuthRateLimiterService rateLimiter,
            Environment environment) {
        this.authenticationManager = authenticationManager;
        this.userDetailsService = userDetailsService;
        this.auditEventService = auditEventService;
        this.totpMfaService = totpMfaService;
        this.rateLimiter = rateLimiter;
        this.environment = environment;
    }

    public boolean isDirectEmailLoginAllowed() {
        return !environment.acceptsProfiles(Profiles.of("prod"))
                && environment.acceptsProfiles(Profiles.of("dev", "demo", "test"));
    }

    public void authenticateAndRedirectToDashboard(String email, String rawPassword) {
        authenticateAndRedirectToDashboard(email, rawPassword, null);
    }

    public void authenticateAndRedirectToDashboard(String email, String rawPassword, String otpCode) {
        String normalizedEmail = email == null ? "" : email.trim().toLowerCase();
        enforceUiRateLimit(normalizedEmail);
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(normalizedEmail, rawPassword));
        if (authentication.getPrincipal() instanceof BidReadyUserPrincipal principal && principal.isMfaEnabled()) {
            if (otpCode == null || otpCode.isBlank()) {
                throw new MfaRequiredException("Authenticator verification code required.");
            }
            if (!totpMfaService.verifyForUser(principal.getUserId(), otpCode)) {
                throw new BadCredentialsException("Invalid 6-digit MFA authenticator code.");
            }
        }
        completeSessionLogin(authentication, normalizedEmail);
    }

    public void authenticateDirectByEmail(String email) {
        if (!isDirectEmailLoginAllowed()) {
            throw new AccessDeniedException("Passwordless saved-email login is disabled in production.");
        }
        String normalizedEmail = email == null ? "" : email.trim().toLowerCase();
        enforceUiRateLimit(normalizedEmail);
        UserDetails userDetails = userDetailsService.loadUserByUsername(normalizedEmail);
        if (!userDetails.isEnabled() || !userDetails.isAccountNonLocked()
                || !userDetails.isAccountNonExpired() || !userDetails.isCredentialsNonExpired()) {
            throw new DisabledException("This account is disabled or locked.");
        }
        if (userDetails instanceof BidReadyUserPrincipal principal && principal.isMfaEnabled()) {
            throw new MfaRequiredException("MFA is enabled on this account — sign in with password and OTP.");
        }
        Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(
                userDetails, null, userDetails.getAuthorities());

        if (userDetails instanceof BidReadyUserPrincipal principal) {
            String roles = principal.getRoleNames().stream().map(Enum::name).collect(Collectors.joining(","));
            auditEventService.recordWithActor(
                    principal.getUserId(), roles, "USER_DIRECT_EMAIL_LOGIN", "User", principal.getUserId(),
                    null, null, Map.of("email", normalizedEmail),
                    "One-click login via saved browser email", null, null);
        }

        completeSessionLogin(authentication, normalizedEmail);
    }

    private void enforceUiRateLimit(String normalizedEmail) {
        VaadinServletRequest req = VaadinServletRequest.getCurrent();
        String clientIp = req != null && req.getRemoteAddr() != null ? req.getRemoteAddr() : "ui-local";
        if (!rateLimiter.tryAcquire("ui:" + clientIp + ":" + normalizedEmail)) {
            throw new AccessDeniedException("Too many login attempts. Please wait 60 seconds and try again.");
        }
    }

    private void completeSessionLogin(Authentication authentication, String normalizedEmail) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);

        VaadinServletRequest req = VaadinServletRequest.getCurrent();
        VaadinServletResponse res = VaadinServletResponse.getCurrent();
        if (req != null && res != null) {
            req.getHttpServletRequest().getSession(true);
            securityContextRepository.saveContext(context, req.getHttpServletRequest(), res.getHttpServletResponse());
        }

        String fullName = normalizedEmail;
        String orgName = "";
        String role = "BIDDER";
        if (authentication.getPrincipal() instanceof BidReadyUserPrincipal principal) {
            fullName = principal.getFullName();
            orgName = principal.getOrganizationName();
            role = principal.getRoleNames().stream().map(Enum::name).findFirst().orElse("BIDDER");
        }

        UI ui = UI.getCurrent();
        if (ui != null) {
            String js = """
                    try {
                      const key = $4;
                      const parsed = JSON.parse(localStorage.getItem(key) || '[]');
                      const filtered = Array.isArray(parsed) ? parsed.filter(a => a && a.email !== $0) : [];
                      filtered.unshift({ email: $0, fullName: $1, organizationName: $2, primaryRole: $3 });
                      localStorage.setItem(key, JSON.stringify(filtered.slice(0, 10)));
                    } catch (e) {}
                    window.location.href = '/';
                    """;
            ui.getPage().executeJs(js, normalizedEmail, fullName, orgName, role, SAVED_ACCOUNTS_KEY);
        }
    }

    public static class MfaRequiredException extends RuntimeException {
        public MfaRequiredException(String message) {
            super(message);
        }
    }
}
