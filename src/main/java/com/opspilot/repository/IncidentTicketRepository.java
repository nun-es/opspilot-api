package com.opspilot.repository;

import com.opspilot.model.IncidentTicket;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IncidentTicketRepository extends JpaRepository<IncidentTicket, UUID> {
    @EntityGraph(attributePaths={"ticket","ticket.service","ticket.requester","ticket.assignedUser","ticket.assignedTeam","ticket.slaPolicy"})
    List<IncidentTicket> findAllByTenantIdAndIncidentIdOrderByAssociatedAtAsc(UUID tenantId, UUID incidentId);
    Optional<IncidentTicket> findByTenantIdAndIncidentIdAndTicketId(UUID tenantId, UUID incidentId, UUID ticketId);
    boolean existsByTenantIdAndIncidentIdAndTicketId(UUID tenantId, UUID incidentId, UUID ticketId);
    List<IncidentTicket> findAllByTenantIdAndTicketIdOrderByAssociatedAtDesc(UUID tenantId, UUID ticketId);
    long countByTenantIdAndIncidentId(UUID tenantId, UUID incidentId);
}
