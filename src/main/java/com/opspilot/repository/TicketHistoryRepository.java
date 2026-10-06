package com.opspilot.repository;

import com.opspilot.model.TicketHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TicketHistoryRepository extends JpaRepository<TicketHistory, UUID> {
    List<TicketHistory> findAllByTicketIdAndTenant_IdOrderByCreatedAtAsc(
            UUID ticketId,
            UUID tenantId
    );
}
