package com.opspilot.repository;
import com.opspilot.model.TicketAttachment;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.util.*;
public interface TicketAttachmentRepository extends JpaRepository<TicketAttachment,UUID>{
 List<TicketAttachment> findAllByTenantIdAndTicketIdOrderByCreatedAtAsc(UUID tenantId,UUID ticketId);
 Optional<TicketAttachment> findByIdAndTenantId(UUID id,UUID tenantId);
 @Query("select coalesce(sum(a.sizeBytes),0) from TicketAttachment a where a.tenant.id=:tenantId") long usedBytes(@Param("tenantId")UUID tenantId);
}
