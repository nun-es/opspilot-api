package com.opspilot.repository;

import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.List;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    boolean existsByTenantAndEmailIgnoreCase(Tenant tenant, String email);

    @EntityGraph(attributePaths = "tenant")
    Optional<User> findByEmailIgnoreCase(String email);

    Optional<User> findByIdAndTenantId(UUID id, UUID tenantId);

    List<User> findAllByTenantIdOrderByNameAsc(UUID tenantId);

    @Query(value = """
            SELECT u.*
            FROM users u
            JOIN user_roles ur
              ON ur.user_id = u.id
             AND ur.tenant_id = u.tenant_id
            JOIN roles r ON r.id = ur.role_id
            WHERE u.tenant_id = :tenantId
              AND u.status = 'ACTIVE'
              AND r.name IN ('MANAGER', 'ADMIN')
            ORDER BY CASE WHEN r.name = 'MANAGER' THEN 0 ELSE 1 END,
                     u.created_at,
                     u.id
            LIMIT 1
            """, nativeQuery = true)
    Optional<User> findSlaEscalationManager(@Param("tenantId") UUID tenantId);
}
