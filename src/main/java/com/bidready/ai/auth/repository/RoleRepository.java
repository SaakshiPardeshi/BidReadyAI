package com.bidready.ai.auth.repository;

import com.bidready.ai.auth.domain.Role;
import com.bidready.ai.auth.domain.RoleName;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface RoleRepository extends JpaRepository<Role, UUID> {
    Optional<Role> findByName(RoleName name);
}
