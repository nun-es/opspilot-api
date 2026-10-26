package com.opspilot.repository;

import com.opspilot.model.TicketAiAnalysis;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

import java.util.Optional;
import java.util.UUID;

public interface TicketAiAnalysisRepository extends JpaRepository<TicketAiAnalysis, UUID> {

    Optional<TicketAiAnalysis> findByTicketIdAndTenantId(UUID ticketId, UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<TicketAiAnalysis> findLockedByTicketIdAndTenantId(UUID ticketId, UUID tenantId);
}
