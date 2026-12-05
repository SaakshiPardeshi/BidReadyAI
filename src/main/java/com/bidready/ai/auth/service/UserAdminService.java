package com.bidready.ai.auth.service;

import com.bidready.ai.auth.domain.Organization;
import com.bidready.ai.auth.domain.OrganizationType;
import com.bidready.ai.auth.domain.Role;
import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.domain.User;
import com.bidready.ai.auth.repository.OrganizationRepository;
import com.bidready.ai.auth.repository.RoleRepository;
import com.bidready.ai.auth.repository.UserRepository;
import com.bidready.ai.auth.web.AuthDtos.CreateUserRequest;
import com.bidready.ai.auth.web.AuthDtos.OrganizationDto;
import com.bidready.ai.auth.web.AuthDtos.UserSummaryDto;
import com.bidready.ai.common.BusinessConflictException;
import com.bidready.ai.common.ResourceNotFoundException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Application service for managing users, role assignments, and organizations.
 */
@Service
public class UserAdminService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final OrganizationRepository organizationRepository;
    private final PasswordEncoder passwordEncoder;

    public UserAdminService(
            UserRepository userRepository,
            RoleRepository roleRepository,
            OrganizationRepository organizationRepository,
            PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.organizationRepository = organizationRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @PreAuthorize("hasRole('SYSTEM_ADMIN')")
    @Transactional(readOnly = true)
    public Page<UserSummaryDto> searchUsers(String query, Pageable pageable) {
        return userRepository.searchUsers(query, pageable).map(this::toSummary);
    }

    @PreAuthorize("hasRole('SYSTEM_ADMIN')")
    @Transactional
    public UserSummaryDto createUser(CreateUserRequest req) {
        if (userRepository.existsByEmailIgnoreCase(req.email())) {
            throw new BusinessConflictException("A user with email '" + req.email() + "' already exists.");
        }
        Organization org = organizationRepository.findById(req.organizationId())
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found: " + req.organizationId()));

        Set<Role> resolvedRoles = new HashSet<>();
        for (RoleName roleName : req.roles()) {
            Role role = roleRepository.findByName(roleName)
                    .orElseThrow(() -> new ResourceNotFoundException("Role not found: " + roleName));
            resolvedRoles.add(role);
        }

        User user = new User(org, req.email(), req.fullName(), passwordEncoder.encode(req.password()), resolvedRoles);
        return toSummary(userRepository.save(user));
    }

    @PreAuthorize("hasRole('SYSTEM_ADMIN')")
    @Transactional
    public UserSummaryDto setUserActiveStatus(UUID userId, boolean active) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));
        user.setActive(active);
        return toSummary(userRepository.save(user));
    }

    @PreAuthorize("hasRole('SYSTEM_ADMIN')")
    @Transactional(readOnly = true)
    public List<OrganizationDto> listOrganizations() {
        return organizationRepository.findAll().stream()
                .map(o -> new OrganizationDto(o.getId(), o.getName(), o.getOrgType(), o.getRegistrationNumber(), o.isActive()))
                .toList();
    }

    @PreAuthorize("hasRole('SYSTEM_ADMIN')")
    @Transactional
    public OrganizationDto createOrganization(String name, OrganizationType orgType, String regNumber) {
        Organization org = organizationRepository.save(new Organization(name, orgType, regNumber));
        return new OrganizationDto(org.getId(), org.getName(), org.getOrgType(), org.getRegistrationNumber(), org.isActive());
    }

    private UserSummaryDto toSummary(User u) {
        return new UserSummaryDto(
                u.getId(),
                u.getEmail(),
                u.getFullName(),
                u.getOrganization().getId(),
                u.getOrganization().getName(),
                u.getRoles().stream().map(Role::getName).collect(Collectors.toSet()),
                u.isActive(),
                u.getCreatedAt()
        );
    }
}
