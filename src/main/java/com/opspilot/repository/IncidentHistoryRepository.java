package com.opspilot.repository;

import com.opspilot.model.IncidentHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface IncidentHistoryRepository extends JpaRepository<IncidentHistory, UUID> {
    List<IncidentHistory> findAllByTenantIdAndIncidentIdOrderByCreatedAtAsc(UUID tenantId, UUID incidentId);
}
