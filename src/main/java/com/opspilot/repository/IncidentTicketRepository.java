package com.opspilot.repository;

import com.opspilot.model.IncidentTicket;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IncidentTicketRepository extends JpaRepository<IncidentTicket, UUID> {
    @EntityGraph(attributePaths={"ticket","ticket.service","ticket.requester","ticket.assignedUser","ticket.assignedTeam","ticket.slaPolicy"})
    List<IncidentTicket> findAllByTenantIdAndIncidentIdOrderByAssociatedAtAsc(UUID tenantId, UUID incidentId);

    @Query("""
        SELECT new com.opspilot.repository.IncidentTicketView(
          link.incidentId, ticket.id, ticket.title, ticket.priority, ticket.status,
          service.id, service.name, link.associationSource, link.similarityScore,
          ticket.createdAt, link.associatedAt
        )
        FROM IncidentTicket link JOIN link.ticket ticket LEFT JOIN ticket.service service
        WHERE link.tenantId=:tenantId AND link.incidentId IN :incidentIds
          AND (:privileged=true OR ticket.assignedUserId=:userId OR EXISTS (
              SELECT member.id FROM TeamMember member
              WHERE member.tenant.id=:tenantId
                AND member.teamId=ticket.assignedTeamId
                AND member.userId=:userId
          ))
        ORDER BY link.incidentId, link.associatedAt
        """)
    List<IncidentTicketView> findResponseLinks(@Param("tenantId") UUID tenantId,
            @Param("incidentIds") Collection<UUID> incidentIds, @Param("userId") UUID userId,
            @Param("privileged") boolean privileged);

    @Query(value="""
        SELECT EXISTS (
          SELECT 1 FROM incident_tickets it JOIN tickets t
            ON t.tenant_id=it.tenant_id AND t.id=it.ticket_id
          WHERE it.tenant_id=:tenantId AND it.incident_id=:incidentId
            AND (t.assigned_user_id=:userId OR EXISTS (
              SELECT 1 FROM team_members tm
              WHERE tm.tenant_id=t.tenant_id AND tm.team_id=t.assigned_team_id AND tm.user_id=:userId
            ))
        )
        """, nativeQuery=true)
    boolean existsAccessibleByIncidentId(@Param("tenantId") UUID tenantId,
            @Param("incidentId") UUID incidentId, @Param("userId") UUID userId);

    Optional<IncidentTicket> findByTenantIdAndIncidentIdAndTicketId(UUID tenantId, UUID incidentId, UUID ticketId);
    boolean existsByTenantIdAndIncidentIdAndTicketId(UUID tenantId, UUID incidentId, UUID ticketId);
    List<IncidentTicket> findAllByTenantIdAndTicketIdOrderByAssociatedAtDesc(UUID tenantId, UUID ticketId);
    long countByTenantIdAndIncidentId(UUID tenantId, UUID incidentId);
}
