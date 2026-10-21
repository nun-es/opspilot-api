package com.opspilot.repository;

import com.opspilot.model.TicketComment;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TicketCommentRepository extends JpaRepository<TicketComment, UUID> {

    @EntityGraph(attributePaths = "author")
    List<TicketComment> findAllByTicketIdAndTenant_IdOrderByCreatedAtAsc(
            UUID ticketId,
            UUID tenantId
    );

    @EntityGraph(attributePaths = "author")
    List<TicketComment> findAllByTicketIdAndTenant_IdAndInternalFalseOrderByCreatedAtAsc(
            UUID ticketId,
            UUID tenantId
    );
}
