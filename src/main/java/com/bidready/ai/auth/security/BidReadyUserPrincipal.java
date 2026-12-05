package com.bidready.ai.auth.security;

import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.domain.User;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Spring Security principal carrying tenant organizationId and role authorities.
 */
public class BidReadyUserPrincipal implements UserDetails {

    private final UUID userId;
    private final UUID organizationId;
    private final String organizationName;
    private final String email;
    private final String fullName;
    private final String passwordHash;
    private final boolean active;
    private final boolean accountNonLocked;
    private final boolean mfaEnabled;
    private final Set<RoleName> roleNames;
    private final Set<GrantedAuthority> authorities;

    public BidReadyUserPrincipal(
            UUID userId,
            UUID organizationId,
            String organizationName,
            String email,
            String fullName,
            String passwordHash,
            boolean active,
            boolean accountNonLocked,
            Set<RoleName> roleNames) {
        this(userId, organizationId, organizationName, email, fullName, passwordHash, active, accountNonLocked, false, roleNames);
    }

    public BidReadyUserPrincipal(
            UUID userId,
            UUID organizationId,
            String organizationName,
            String email,
            String fullName,
            String passwordHash,
            boolean active,
            boolean accountNonLocked,
            boolean mfaEnabled,
            Set<RoleName> roleNames) {
        this.userId = userId;
        this.organizationId = organizationId;
        this.organizationName = organizationName;
        this.email = email;
        this.fullName = fullName;
        this.passwordHash = passwordHash;
        this.active = active;
        this.accountNonLocked = accountNonLocked;
        this.mfaEnabled = mfaEnabled;
        this.roleNames = Set.copyOf(roleNames);
        this.authorities = roleNames.stream()
                .map(r -> new SimpleGrantedAuthority(r.asAuthority()))
                .collect(Collectors.toUnmodifiableSet());
    }

    public static BidReadyUserPrincipal fromEntity(User user) {
        boolean notLocked = user.getLockedUntil() == null || user.getLockedUntil().isBefore(Instant.now());
        Set<RoleName> roles = user.getRoles().stream()
                .map(r -> r.getName())
                .collect(Collectors.toSet());
        return new BidReadyUserPrincipal(
                user.getId(),
                user.getOrganization().getId(),
                user.getOrganization().getName(),
                user.getEmail(),
                user.getFullName(),
                user.getPasswordHash(),
                user.isActive() && user.getOrganization().isActive(),
                notLocked,
                user.isMfaEnabled(),
                roles
        );
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public String getOrganizationName() {
        return organizationName;
    }

    public String getFullName() {
        return fullName;
    }

    public Set<RoleName> getRoleNames() {
        return roleNames;
    }

    public boolean hasRole(RoleName role) {
        return roleNames.contains(role);
    }

    public boolean isMfaEnabled() {
        return mfaEnabled;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return accountNonLocked;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return active;
    }
}
