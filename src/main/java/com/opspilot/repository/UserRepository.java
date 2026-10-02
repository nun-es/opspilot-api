package com.opspilot.repository;

import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    boolean existsByTenantAndEmailIgnoreCase(Tenant tenant, String email);

    @EntityGraph(attributePaths = "tenant")
    Optional<User> findByEmailIgnoreCase(String email);

    Optional<User> findByIdAndTenantId(UUID id, UUID tenantId);
}
