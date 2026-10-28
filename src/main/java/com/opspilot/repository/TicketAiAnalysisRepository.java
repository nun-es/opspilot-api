package com.opspilot.repository;

import com.opspilot.model.TicketAiAnalysis;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface TicketAiAnalysisRepository extends JpaRepository<TicketAiAnalysis, UUID> {

    Optional<TicketAiAnalysis> findByTicketIdAndTenantId(UUID ticketId, UUID tenantId);
}
