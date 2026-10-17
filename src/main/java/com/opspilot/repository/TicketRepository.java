package com.opspilot.repository;

import com.opspilot.model.Ticket;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TicketRepository extends JpaRepository<Ticket, UUID> {
    @EntityGraph(attributePaths = {
            "service", "requester", "assignedUser", "assignedTeam", "slaPolicy"
    })
    List<Ticket> findAllByTenantId(UUID tenantId);

    @EntityGraph(attributePaths = {
            "service", "requester", "assignedUser", "assignedTeam", "slaPolicy"
    })
    Optional<Ticket> findByIdAndTenantId(UUID id, UUID tenantId);

    Optional<Ticket> findByIdAndTenant_Id(
            UUID id,
            UUID tenantId
    );

    @Query("""
            SELECT ticket
            FROM Ticket ticket
            WHERE ticket.id = :ticketId
              AND ticket.tenant.id = :tenantId
              AND (
                  ticket.assignedUserId = :userId
                  OR EXISTS (
                      SELECT member.id
                      FROM TeamMember member
                      WHERE member.tenant.id = :tenantId
                        AND member.teamId = ticket.assignedTeamId
                        AND member.userId = :userId
                  )
              )
            """)
    Optional<Ticket> findAgentAccessibleById(
            @Param("ticketId") UUID ticketId,
            @Param("tenantId") UUID tenantId,
            @Param("userId") UUID userId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Ticket> findForEmbeddingByIdAndTenant_Id(UUID id, UUID tenantId);
}
