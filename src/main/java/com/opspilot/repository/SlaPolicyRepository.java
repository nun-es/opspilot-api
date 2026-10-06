package com.opspilot.repository;

import com.opspilot.enums.TicketPriority;
import com.opspilot.model.SlaPolicy;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SlaPolicyRepository extends JpaRepository<SlaPolicy, UUID> {

    List<SlaPolicy> findAllByTenantId(UUID tenantId);

    Optional<SlaPolicy> findByIdAndTenantId(UUID id, UUID tenantId);

    Optional<SlaPolicy> findByTenantIdAndManagedServiceIdAndPriorityAndActiveTrue(
            UUID tenantId,
            UUID managedServiceId,
            TicketPriority priority
    );

    boolean existsByTenantIdAndManagedServiceIdAndPriority(
            UUID tenantId,
            UUID managedServiceId,
            TicketPriority priority
    );

    boolean existsByTenantIdAndManagedServiceIdAndPriorityAndIdNot(
            UUID tenantId,
            UUID managedServiceId,
            TicketPriority priority,
            UUID id
    );
}
