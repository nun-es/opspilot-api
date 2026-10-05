package com.opspilot.repository;

import com.opspilot.model.ManagedService;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ManagedServiceRepository extends JpaRepository<ManagedService, UUID> {
    List<ManagedService> findAllByTenantId(UUID tenantId);

    Optional<ManagedService> findByIdAndTenantId(UUID id, UUID tenantId);

    boolean existsByNameAndTenantId(String name, UUID tenantId);

    boolean existsByNameAndTenantIdAndIdNot(String name, UUID tenantId, UUID id);
}
