package com.opspilot.repository;

import com.opspilot.model.TicketSlaAlert;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TicketSlaAlertRepository extends JpaRepository<TicketSlaAlert, UUID> {

    Page<TicketSlaAlert> findByTenant_Id(UUID tenantId, Pageable pageable);

    Optional<TicketSlaAlert> findByIdAndTenant_Id(UUID id, UUID tenantId);

    Page<TicketSlaAlert> findByTenant_IdAndTicket_Id(
            UUID tenantId,
            UUID ticketId,
            Pageable pageable
    );

    @Query("""
            SELECT alert
            FROM TicketSlaAlert alert
            WHERE alert.tenant.id = :tenantId
              AND (
                  alert.ticket.assignedUserId = :userId
                  OR EXISTS (
                      SELECT member.id
                      FROM TeamMember member
                      WHERE member.tenant.id = :tenantId
                        AND member.teamId = alert.ticket.assignedTeamId
                        AND member.userId = :userId
                  )
              )
            """)
    Page<TicketSlaAlert> findAgentAccessible(
            @Param("tenantId") UUID tenantId,
            @Param("userId") UUID userId,
            Pageable pageable
    );

    @Query("""
            SELECT alert
            FROM TicketSlaAlert alert
            WHERE alert.id = :alertId
              AND alert.tenant.id = :tenantId
              AND (
                  alert.ticket.assignedUserId = :userId
                  OR EXISTS (
                      SELECT member.id
                      FROM TeamMember member
                      WHERE member.tenant.id = :tenantId
                        AND member.teamId = alert.ticket.assignedTeamId
                        AND member.userId = :userId
                  )
              )
            """)
    Optional<TicketSlaAlert> findAgentAccessibleById(
            @Param("alertId") UUID alertId,
            @Param("tenantId") UUID tenantId,
            @Param("userId") UUID userId
    );

    @Modifying
    @Query(value = """
            WITH params AS (
                SELECT CAST(:stage AS TEXT) AS stage
            )
            INSERT INTO ticket_sla_alerts (
                id,
                tenant_id,
                ticket_id,
                recipient_user_id,
                kind,
                due_at,
                status,
                created_at
            )
            SELECT
                gen_random_uuid(),
                t.tenant_id,
                t.id,
                recipient.id,
                CONCAT(target.sla_type, '_', p.stage),
                target.due_at,
                'PENDING',
                CURRENT_TIMESTAMP
            FROM tickets t
            CROSS JOIN params p

            CROSS JOIN LATERAL (
                VALUES
                    (
                        'FIRST_RESPONSE',
                        t.first_response_due_at,
                        t.first_response_warning_at,
                        t.first_response_at IS NULL
                    ),
                    (
                        'RESOLUTION',
                        t.resolution_due_at,
                        t.resolution_warning_at,
                        t.resolved_at IS NULL
                    )
            ) AS target(
                sla_type,
                due_at,
                warning_at,
                awaiting_action
            )

            LEFT JOIN users assignee
                ON assignee.id = t.assigned_user_id
                AND assignee.tenant_id = t.tenant_id
                AND assignee.status = 'ACTIVE'

            LEFT JOIN LATERAL (
                SELECT u.id
                FROM user_roles ur
                JOIN users u
                    ON u.id = ur.user_id
                    AND u.tenant_id = ur.tenant_id
                JOIN roles r
                    ON r.id = ur.role_id
                WHERE ur.tenant_id = t.tenant_id
                  AND u.status = 'ACTIVE'
                  AND r.name IN ('MANAGER', 'ADMIN')
                ORDER BY
                    CASE WHEN r.name = 'MANAGER' THEN 0 ELSE 1 END,
                    u.created_at,
                    u.id
                LIMIT 1
            ) manager ON TRUE

            CROSS JOIN LATERAL (
                SELECT CASE
                    WHEN p.stage = 'WARNING'
                        THEN COALESCE(assignee.id, manager.id)
                    ELSE manager.id
                END AS id
            ) recipient

            WHERE t.status NOT IN (
                'RESOLVED', 'CLOSED', 'CANCELLED'
            )
              AND target.awaiting_action
              AND target.due_at IS NOT NULL
              AND recipient.id IS NOT NULL
              AND (
                  (
                      p.stage = 'WARNING'
                      AND target.due_at > CURRENT_TIMESTAMP
                      AND target.warning_at IS NOT NULL
                      AND target.warning_at <= CURRENT_TIMESTAMP
                  )
                  OR
                  (
                      p.stage = 'BREACH'
                      AND target.due_at <= CURRENT_TIMESTAMP
                  )
              )

            ON CONFLICT ON CONSTRAINT uq_sla_alert_cycle
            DO UPDATE SET recipient_user_id = EXCLUDED.recipient_user_id
            WHERE ticket_sla_alerts.status = 'PENDING'
              AND ticket_sla_alerts.recipient_user_id
                    IS DISTINCT FROM EXCLUDED.recipient_user_id
            """, nativeQuery = true)
    int insertEligibleAlerts(@Param("stage") String stage);


    @Query(value = """
            SELECT a.*
            FROM ticket_sla_alerts a
            WHERE a.status = 'PENDING'
              AND (
                  a.last_published_at IS NULL
                  OR a.last_published_at < :retryBefore
              )
            ORDER BY a.created_at ASC, a.id ASC
            LIMIT :batchSize
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<TicketSlaAlert> lockPendingForPublication(
            @Param("retryBefore") Instant retryBefore,
            @Param("batchSize") int batchSize
    );


    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT a
            FROM TicketSlaAlert a
            WHERE a.id = :alertId
            """)
    Optional<TicketSlaAlert> findForProcessing(
            @Param("alertId") UUID alertId
    );


}
