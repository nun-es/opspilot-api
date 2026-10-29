package com.opspilot.repository;

import com.opspilot.model.IncidentContainmentAnalysis;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface IncidentContainmentAnalysisRepository extends JpaRepository<IncidentContainmentAnalysis, UUID> {
    Optional<IncidentContainmentAnalysis> findByTenantIdAndIncidentIdAndUserId(UUID tenantId, UUID incidentId, UUID userId);
}
