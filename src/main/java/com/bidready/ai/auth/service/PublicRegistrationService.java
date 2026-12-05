package com.bidready.ai.auth.service;

import com.bidready.ai.audit.service.AuditEventService;
import com.bidready.ai.auth.domain.Organization;
import com.bidready.ai.auth.domain.OrganizationType;
import com.bidready.ai.auth.domain.Role;
import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.domain.User;
import com.bidready.ai.auth.repository.OrganizationRepository;
import com.bidready.ai.auth.repository.RoleRepository;
import com.bidready.ai.auth.repository.UserRepository;
import com.bidready.ai.auth.web.AuthDtos.RegisterRequest;
import com.bidready.ai.auth.web.AuthDtos.UserSummaryDto;
import com.bidready.ai.common.BusinessConflictException;
import com.bidready.ai.common.ResourceNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Self-service email registration service for new bidder organizations.
 * Always assigns the least-privileged BIDDER role inside an isolated BIDDER_ORG tenant.
 */
@Service
public class PublicRegistrationService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final OrganizationRepository organizationRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditEventService auditEventService;

    public PublicRegistrationService(
            UserRepository userRepository,
            RoleRepository roleRepository,
            OrganizationRepository organizationRepository,
            PasswordEncoder passwordEncoder,
            AuditEventService auditEventService) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.organizationRepository = organizationRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditEventService = auditEventService;
    }

    @Transactional
    public UserSummaryDto registerBidderWithEmail(RegisterRequest req) {
        PasswordStrength strength = evaluatePasswordStrength(req.password());
        if (!strength.valid()) {
            throw new IllegalArgumentException(strength.message());
        }
        String normalizedEmail = req.email().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new BusinessConflictException("An account with email '" + normalizedEmail + "' already exists.");
        }

        Organization org = organizationRepository.save(
                new Organization(req.organizationName().trim(), OrganizationType.BIDDER_ORG, null));
        Role bidderRole = roleRepository.findByName(RoleName.BIDDER)
                .orElseThrow(() -> new ResourceNotFoundException("Missing BIDDER role in database."));

        User saved = userRepository.save(new User(
                org,
                normalizedEmail,
                req.fullName().trim(),
                passwordEncoder.encode(req.password()),
                Set.of(bidderRole)));

        auditEventService.recordWithActor(
                saved.getId(), RoleName.BIDDER.name(), "USER_SELF_REGISTERED", "User", saved.getId(),
                null, null,
                Map.of("email", normalizedEmail, "organization", org.getName()),
                "Self-service bidder registration via email", null, null);

        return new UserSummaryDto(
                saved.getId(),
                saved.getEmail(),
                saved.getFullName(),
                org.getId(),
                org.getName(),
                saved.getRoles().stream().map(Role::getName).collect(Collectors.toSet()),
                saved.isActive(),
                saved.getCreatedAt()
        );
    }

    public static PasswordStrength evaluatePasswordStrength(String password) {
        if (password == null || password.isEmpty()) {
            return new PasswordStrength(false, "", "#64748b");
        }
        if (password.length() < 5) {
            return new PasswordStrength(false, "Very weak — not strong enough", "#dc2626");
        }
        boolean hasLetter = password.chars().anyMatch(Character::isLetter);
        boolean hasDigit = password.chars().anyMatch(Character::isDigit);
        boolean hasSpecial = password.chars().anyMatch(ch -> !Character.isLetterOrDigit(ch) && !Character.isWhitespace(ch));
        int categories = (hasLetter ? 1 : 0) + (hasDigit ? 1 : 0) + (hasSpecial ? 1 : 0);

        if (categories <= 1) {
            return new PasswordStrength(false, "Weak — not strong enough", "#ea580c");
        }
        if (categories == 2) {
            return new PasswordStrength(false, "Not strong enough", "#d97706");
        }
        if (password.length() >= 8) {
            return new PasswordStrength(true, "Very strong", "#15803d");
        }
        return new PasswordStrength(true, "Strong", "#16a34a");
    }

    public record PasswordStrength(boolean valid, String message, String colorHex) {
    }
}
