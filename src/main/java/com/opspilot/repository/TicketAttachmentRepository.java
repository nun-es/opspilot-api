package com.opspilot.repository;

import com.opspilot.model.TicketAttachment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TicketAttachmentRepository
        extends JpaRepository<TicketAttachment, UUID> {

    Optional<TicketAttachment> findByIdAndTicket_IdAndTicket_Tenant_Id(
            UUID attachmentId,
            UUID ticketId,
            UUID tenantId
    );

    List<TicketAttachment> findAllByTicket_IdAndTicket_Tenant_IdOrderByCreatedAtAsc(
            UUID ticketId,
            UUID tenantId
    );
}
