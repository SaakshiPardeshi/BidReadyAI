package com.bidready.ai.auth.service;

import com.bidready.ai.auth.domain.Organization;
import com.bidready.ai.auth.domain.OrganizationType;
import com.bidready.ai.auth.domain.Role;
import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.domain.User;
import com.bidready.ai.auth.repository.OrganizationRepository;
import com.bidready.ai.auth.repository.RoleRepository;
import com.bidready.ai.auth.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

/**
 * Seeds baseline dev/demo organizations and 5 role accounts ONLY in 'dev', 'demo', or 'test' profiles.
 * Never activates in 'default' or 'prod' profiles.
 */
@Component
@Order(1)
@Profile({"dev", "demo", "test"})
public class DevUserSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevUserSeeder.class);

    private final OrganizationRepository organizationRepository;
    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public DevUserSeeder(
            OrganizationRepository organizationRepository,
            RoleRepository roleRepository,
            UserRepository userRepository,
            PasswordEncoder passwordEncoder) {
        this.organizationRepository = organizationRepository;
        this.roleRepository = roleRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (userRepository.count() > 0) {
            return;
        }
        Organization platformOrg = organizationRepository.save(
                new Organization("BidReady Platform Admin", OrganizationType.PLATFORM_ADMIN, "ADMIN-001"));
        Organization procuringOrg = organizationRepository.save(
                new Organization("National Smart Energy Grid Corporation", OrganizationType.PROCURING_ENTITY, "PSU-NSEG-2026"));
        Organization auditOrg = organizationRepository.save(
                new Organization("Public Procurement Audit Directorate", OrganizationType.AUDIT_BODY, "AUD-PPAD-2026"));
        Organization bidderOrg = organizationRepository.save(
                new Organization("Aarav GridTech Solutions Pvt. Ltd.", OrganizationType.BIDDER_ORG, "UDYAM-MH-01-0042891"));

        seedUser(platformOrg, "admin@bidready.local", "System Administrator", "Admin@12345", RoleName.SYSTEM_ADMIN);
        seedUser(procuringOrg, "officer@bidready.local", "Procurement Officer", "Officer@12345", RoleName.PROCUREMENT_OFFICER);
        seedUser(procuringOrg, "analyst@bidready.local", "Verification Analyst", "Analyst@12345", RoleName.VERIFICATION_ANALYST);
        seedUser(bidderOrg, "bidder@bidready.local", "Aarav GridTech Bidder", "Bidder@12345", RoleName.BIDDER);
        seedUser(auditOrg, "auditor@bidready.local", "Compliance Auditor", "Auditor@12345", RoleName.AUDITOR);

        log.info("Seeded 5 default dev/demo users across 4 organizations.");
    }

    private void seedUser(Organization org, String email, String fullName, String rawPassword, RoleName roleName) {
        Role role = roleRepository.findByName(roleName)
                .orElseThrow(() -> new IllegalStateException("Missing seeded role: " + roleName));
        userRepository.save(new User(org, email, fullName, passwordEncoder.encode(rawPassword), Set.of(role)));
    }
}
