package com.opspilot.repository;

import com.opspilot.model.Ticket;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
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

    @Query(value = """
            SELECT t.id FROM tickets t
            WHERE t.tenant_id = :tenantId
              AND (cast(:status as text) IS NULL OR t.status = cast(:status as text))
              AND (cast(:priority as text) IS NULL OR t.priority = cast(:priority as text))
              AND (cast(:teamId as uuid) IS NULL OR t.assigned_team_id = cast(:teamId as uuid))
              AND (:search = '' OR position(:search in lower(t.title)) > 0
                   OR position(:identifier in replace(cast(t.id as text), '-', '')) > 0)
            ORDER BY
              CASE WHEN :sort = 'created-asc' THEN t.created_at END ASC,
              CASE WHEN :sort = 'created-desc' THEN t.created_at END DESC,
              CASE WHEN :sort = 'priority-asc' THEN
                CASE t.priority WHEN 'LOW' THEN 1 WHEN 'MEDIUM' THEN 2 WHEN 'HIGH' THEN 3 ELSE 4 END END ASC,
              CASE WHEN :sort = 'priority-desc' THEN
                CASE t.priority WHEN 'LOW' THEN 1 WHEN 'MEDIUM' THEN 2 WHEN 'HIGH' THEN 3 ELSE 4 END END DESC,
              t.created_at DESC, t.id ASC
            """, countQuery = """
            SELECT count(*) FROM tickets t
            WHERE t.tenant_id = :tenantId
              AND (cast(:status as text) IS NULL OR t.status = cast(:status as text))
              AND (cast(:priority as text) IS NULL OR t.priority = cast(:priority as text))
              AND (cast(:teamId as uuid) IS NULL OR t.assigned_team_id = cast(:teamId as uuid))
              AND (:search = '' OR position(:search in lower(t.title)) > 0
                   OR position(:identifier in replace(cast(t.id as text), '-', '')) > 0)
            """, nativeQuery = true)
    Page<UUID> findPageIds(@Param("tenantId") UUID tenantId, @Param("status") String status,
                          @Param("priority") String priority, @Param("teamId") UUID teamId,
                          @Param("search") String search, @Param("identifier") String identifier,
                          @Param("sort") String sort, Pageable pageable);

    @Query(value = """
            SELECT t.id FROM tickets t
            WHERE t.tenant_id = :tenantId
              AND (
                (:scope = 'REQUESTED' AND t.requester_id = cast(:userId as uuid))
                OR (:scope = 'ASSIGNED' AND (
                  t.assigned_user_id = cast(:userId as uuid)
                  OR EXISTS (
                    SELECT 1 FROM team_members tm
                    WHERE tm.tenant_id = :tenantId
                      AND tm.team_id = t.assigned_team_id
                      AND tm.user_id = cast(:userId as uuid)
                  )
                ))
              )
              AND (cast(:status as text) IS NULL OR t.status = cast(:status as text))
              AND (cast(:priority as text) IS NULL OR t.priority = cast(:priority as text))
              AND (cast(:teamId as uuid) IS NULL OR t.assigned_team_id = cast(:teamId as uuid))
              AND (:search = '' OR position(:search in lower(t.title)) > 0
                   OR position(:identifier in replace(cast(t.id as text), '-', '')) > 0)
            ORDER BY
              CASE WHEN :sort = 'created-asc' THEN t.created_at END ASC,
              CASE WHEN :sort = 'created-desc' THEN t.created_at END DESC,
              CASE WHEN :sort = 'priority-asc' THEN
                CASE t.priority WHEN 'LOW' THEN 1 WHEN 'MEDIUM' THEN 2 WHEN 'HIGH' THEN 3 ELSE 4 END END ASC,
              CASE WHEN :sort = 'priority-desc' THEN
                CASE t.priority WHEN 'LOW' THEN 1 WHEN 'MEDIUM' THEN 2 WHEN 'HIGH' THEN 3 ELSE 4 END END DESC,
              t.created_at DESC, t.id ASC
            """, countQuery = """
            SELECT count(*) FROM tickets t
            WHERE t.tenant_id = :tenantId
              AND (
                (:scope = 'REQUESTED' AND t.requester_id = cast(:userId as uuid))
                OR (:scope = 'ASSIGNED' AND (
                  t.assigned_user_id = cast(:userId as uuid)
                  OR EXISTS (
                    SELECT 1 FROM team_members tm
                    WHERE tm.tenant_id = :tenantId
                      AND tm.team_id = t.assigned_team_id
                      AND tm.user_id = cast(:userId as uuid)
                  )
                ))
              )
              AND (cast(:status as text) IS NULL OR t.status = cast(:status as text))
              AND (cast(:priority as text) IS NULL OR t.priority = cast(:priority as text))
              AND (cast(:teamId as uuid) IS NULL OR t.assigned_team_id = cast(:teamId as uuid))
              AND (:search = '' OR position(:search in lower(t.title)) > 0
                   OR position(:identifier in replace(cast(t.id as text), '-', '')) > 0)
            """, nativeQuery = true)
    Page<UUID> findAccessiblePageIds(
            @Param("tenantId") UUID tenantId,
            @Param("userId") UUID userId,
            @Param("scope") String scope,
            @Param("status") String status,
            @Param("priority") String priority,
            @Param("teamId") UUID teamId,
            @Param("search") String search,
            @Param("identifier") String identifier,
            @Param("sort") String sort,
            Pageable pageable
    );

    @EntityGraph(attributePaths = {"service", "requester", "assignedUser", "assignedTeam", "slaPolicy"})
    List<Ticket> findByTenantIdAndIdIn(UUID tenantId, List<UUID> ids);

    @Query(value = """
            SELECT count(*) AS total,
              count(*) FILTER (WHERE status IN ('OPEN', 'ASSIGNED', 'IN_PROGRESS', 'WAITING_FOR_CUSTOMER')) AS active,
              count(*) FILTER (WHERE status IN ('OPEN', 'ASSIGNED', 'IN_PROGRESS', 'WAITING_FOR_CUSTOMER')
                AND priority IN ('HIGH', 'CRITICAL')) AS urgent
            FROM tickets WHERE tenant_id = :tenantId
            """, nativeQuery = true)
    TicketSummaryProjection summarize(@Param("tenantId") UUID tenantId);

    @Query(value = """
            SELECT count(*) AS total,
              count(*) FILTER (WHERE status IN ('OPEN', 'ASSIGNED', 'IN_PROGRESS', 'WAITING_FOR_CUSTOMER')) AS active,
              count(*) FILTER (WHERE status IN ('OPEN', 'ASSIGNED', 'IN_PROGRESS', 'WAITING_FOR_CUSTOMER')
                AND priority IN ('HIGH', 'CRITICAL')) AS urgent
            FROM tickets t
            WHERE t.tenant_id = :tenantId
              AND (
                (:scope = 'REQUESTED' AND t.requester_id = cast(:userId as uuid))
                OR (:scope = 'ASSIGNED' AND (
                  t.assigned_user_id = cast(:userId as uuid)
                  OR EXISTS (
                    SELECT 1 FROM team_members tm
                    WHERE tm.tenant_id = :tenantId
                      AND tm.team_id = t.assigned_team_id
                      AND tm.user_id = cast(:userId as uuid)
                  )
                ))
              )
            """, nativeQuery = true)
    TicketSummaryProjection summarizeAccessible(
            @Param("tenantId") UUID tenantId,
            @Param("userId") UUID userId,
            @Param("scope") String scope
    );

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

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Ticket> findForAiAnalysisByIdAndTenant_Id(UUID id, UUID tenantId);
}
