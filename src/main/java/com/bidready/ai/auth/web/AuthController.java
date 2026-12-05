package com.bidready.ai.auth.web;

import com.bidready.ai.audit.service.AuditEventService;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.auth.security.JwtTokenService;
import com.bidready.ai.auth.security.TotpMfaService;
import com.bidready.ai.auth.service.PublicRegistrationService;
import com.bidready.ai.auth.web.AuthDtos.LoginRequest;
import com.bidready.ai.auth.web.AuthDtos.LoginResponse;
import com.bidready.ai.auth.web.AuthDtos.MfaCodeRequest;
import com.bidready.ai.auth.web.AuthDtos.MfaSetupResponse;
import com.bidready.ai.auth.web.AuthDtos.RegisterRequest;
import com.bidready.ai.auth.web.AuthDtos.UserSummaryDto;
import com.bidready.ai.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.stream.Collectors;

/**
 * REST authentication, TOTP MFA management, & self-registration endpoints for token-based API access.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final JwtTokenService jwtTokenService;
    private final AuditEventService auditEventService;
    private final PublicRegistrationService registrationService;
    private final TotpMfaService totpMfaService;

    public AuthController(
            AuthenticationManager authenticationManager,
            JwtTokenService jwtTokenService,
            AuditEventService auditEventService,
            PublicRegistrationService registrationService,
            TotpMfaService totpMfaService) {
        this.authenticationManager = authenticationManager;
        this.jwtTokenService = jwtTokenService;
        this.auditEventService = auditEventService;
        this.registrationService = registrationService;
        this.totpMfaService = totpMfaService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<LoginResponse> register(@Valid @RequestBody RegisterRequest request) {
        registrationService.registerBidderWithEmail(request);
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.email().trim().toLowerCase(), request.password()));
        BidReadyUserPrincipal principal = (BidReadyUserPrincipal) authentication.getPrincipal();
        String token = jwtTokenService.generateToken(principal);
        return ApiResponse.created(new LoginResponse(token, "Bearer", toSummary(principal)),
                "Account registered successfully");
    }

    @PostMapping("/login")
    public ApiResponse<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.email().trim().toLowerCase(), request.password()));
        BidReadyUserPrincipal principal = (BidReadyUserPrincipal) authentication.getPrincipal();
        if (principal.isMfaEnabled() && !totpMfaService.verifyForUser(principal.getUserId(), request.otpCode())) {
            throw new BadCredentialsException("Valid 6-digit MFA authenticator code is required.");
        }
        String token = jwtTokenService.generateToken(principal);
        String roles = principal.getRoleNames().stream().map(Enum::name).collect(Collectors.joining(","));
        auditEventService.recordWithActor(
                principal.getUserId(), roles, "USER_LOGIN", "User", principal.getUserId(),
                null, null, Map.of("email", principal.getUsername(), "mfaVerified", principal.isMfaEnabled()),
                "JWT authentication succeeded", null, null);
        return ApiResponse.ok(new LoginResponse(token, "Bearer", toSummary(principal)));
    }

    @PostMapping("/mfa/setup")
    public ApiResponse<MfaSetupResponse> setupMfa(@AuthenticationPrincipal BidReadyUserPrincipal principal) {
        var setup = totpMfaService.initiateSetup(principal.getUserId());
        return ApiResponse.ok(new MfaSetupResponse(setup.secret(), setup.otpAuthUri(), setup.email()));
    }

    @PostMapping("/mfa/enable")
    public ApiResponse<String> enableMfa(
            @AuthenticationPrincipal BidReadyUserPrincipal principal,
            @Valid @RequestBody MfaCodeRequest request) {
        totpMfaService.enableMfa(principal.getUserId(), request.otpCode());
        return ApiResponse.ok("TOTP multi-factor authentication enabled.");
    }

    @PostMapping("/mfa/disable")
    public ApiResponse<String> disableMfa(
            @AuthenticationPrincipal BidReadyUserPrincipal principal,
            @Valid @RequestBody MfaCodeRequest request) {
        totpMfaService.disableMfa(principal.getUserId(), request.otpCode());
        return ApiResponse.ok("TOTP multi-factor authentication disabled.");
    }

    @PostMapping("/logout")
    public ApiResponse<String> logout() {
        return ApiResponse.ok("Logged out. Discard bearer token on client.");
    }

    @GetMapping("/me")
    public ApiResponse<UserSummaryDto> me(@AuthenticationPrincipal BidReadyUserPrincipal principal) {
        return ApiResponse.ok(toSummary(principal));
    }

    private UserSummaryDto toSummary(BidReadyUserPrincipal p) {
        return new UserSummaryDto(
                p.getUserId(),
                p.getUsername(),
                p.getFullName(),
                p.getOrganizationId(),
                p.getOrganizationName(),
                p.getRoleNames(),
                p.isEnabled(),
                null
        );
    }
}
