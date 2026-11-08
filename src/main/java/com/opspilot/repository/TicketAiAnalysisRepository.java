package com.opspilot.repository;

import com.opspilot.model.TicketAiAnalysis;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface TicketAiAnalysisRepository extends JpaRepository<TicketAiAnalysis, UUID> {

    Optional<TicketAiAnalysis> findByTicketIdAndTenantId(UUID ticketId, UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT analysis
            FROM TicketAiAnalysis analysis
            WHERE analysis.ticketId = :ticketId
              AND analysis.tenant.id = :tenantId
            """)
    Optional<TicketAiAnalysis> findForProcessing(
            @Param("ticketId") UUID ticketId,
            @Param("tenantId") UUID tenantId
    );
}
