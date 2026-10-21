package com.opspilot.repository;

import com.opspilot.model.Ticket;
import com.opspilot.repository.projection.DashboardDailyTrendProjection;
import com.opspilot.repository.projection.DashboardOverviewProjection;
import com.opspilot.repository.projection.DashboardSlaProjection;
import com.opspilot.repository.projection.DashboardTeamProjection;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Read-only aggregate queries for management dashboards. */
public interface DashboardQueryRepository extends Repository<Ticket, UUID> {

    @Query(value = """
        WITH scoped AS (
            SELECT
                t.status,
                t.first_response_due_at,
                t.first_response_at,
                t.first_response_warning_at,
                t.resolution_due_at,
                t.resolution_warning_at,
                t.resolved_at,
                (t.status IN ('OPEN','ASSIGNED','IN_PROGRESS','WAITING_FOR_CUSTOMER')) AS active,
                COALESCE(
                    (t.first_response_at IS NULL AND t.first_response_due_at <= :now)
                    OR (t.resolved_at IS NULL AND t.resolution_due_at <= :now),
                    FALSE
                ) AS overdue,
                COALESCE(
                    (t.first_response_at IS NULL
                        AND t.first_response_warning_at <= :now
                        AND t.first_response_due_at > :now)
                    OR (t.resolved_at IS NULL
                        AND t.resolution_warning_at <= :now
                        AND t.resolution_due_at > :now),
                    FALSE
                ) AS at_risk
            FROM tickets t
            WHERE t.tenant_id = :tenantId
              AND t.created_at >= :startAt
              AND t.created_at < :endAt
              AND (CAST(:teamId AS uuid) IS NULL OR t.assigned_team_id = CAST(:teamId AS uuid))
              AND (CAST(:priority AS text) IS NULL OR t.priority = CAST(:priority AS text))
        )
        SELECT
            COUNT(*) AS "totalTickets",
            COUNT(*) FILTER (WHERE active) AS "activeTickets",
            COUNT(*) FILTER (WHERE active AND overdue) AS "breachedTickets",
            COUNT(*) FILTER (WHERE active AND at_risk AND NOT overdue) AS "atRiskTickets",
            COUNT(*) FILTER (WHERE resolved_at IS NOT NULL AND resolution_due_at IS NOT NULL)
                AS "resolvedWithSla",
            COUNT(*) FILTER (WHERE resolved_at IS NOT NULL AND resolution_due_at IS NOT NULL
                                  AND resolved_at <= resolution_due_at)
                AS "resolvedWithinSla"
        FROM scoped
        """, nativeQuery = true)
    DashboardOverviewProjection overview(
            @Param("tenantId") UUID tenantId,
            @Param("startAt") Instant startAt,
            @Param("endAt") Instant endAt,
            @Param("now") Instant now,
            @Param("teamId") UUID teamId,
            @Param("priority") String priority
    );

    @Query(value = """
        SELECT
            COUNT(*) FILTER (
                WHERE t.first_response_at IS NOT NULL
                  AND t.first_response_due_at IS NOT NULL
            ) AS "firstResponseCompleted",
            COUNT(*) FILTER (
                WHERE t.first_response_at IS NOT NULL
                  AND t.first_response_due_at IS NOT NULL
                  AND t.first_response_at <= t.first_response_due_at
            ) AS "firstResponseWithinSla",
            COUNT(*) FILTER (
                WHERE t.resolved_at IS NOT NULL
                  AND t.resolution_due_at IS NOT NULL
            ) AS "resolutionCompleted",
            COUNT(*) FILTER (
                WHERE t.resolved_at IS NOT NULL
                  AND t.resolution_due_at IS NOT NULL
                  AND t.resolved_at <= t.resolution_due_at
            ) AS "resolutionWithinSla",
            COUNT(*) FILTER (
                WHERE t.status IN ('OPEN','ASSIGNED','IN_PROGRESS','WAITING_FOR_CUSTOMER')
                  AND t.first_response_at IS NULL
                  AND t.first_response_due_at <= :now
            ) AS "firstResponseOverdue",
            COUNT(*) FILTER (
                WHERE t.status IN ('OPEN','ASSIGNED','IN_PROGRESS','WAITING_FOR_CUSTOMER')
                  AND t.resolved_at IS NULL
                  AND t.resolution_due_at <= :now
            ) AS "resolutionOverdue"
        FROM tickets t
        WHERE t.tenant_id = :tenantId
          AND t.created_at >= :startAt
          AND t.created_at < :endAt
          AND (CAST(:teamId AS uuid) IS NULL OR t.assigned_team_id = CAST(:teamId AS uuid))
              AND (CAST(:priority AS text) IS NULL OR t.priority = CAST(:priority AS text))
        """, nativeQuery = true)
    DashboardSlaProjection sla(
            @Param("tenantId") UUID tenantId,
            @Param("startAt") Instant startAt,
            @Param("endAt") Instant endAt,
            @Param("now") Instant now,
            @Param("teamId") UUID teamId,
            @Param("priority") String priority
    );

    @Query(value = """
        WITH scoped AS (
            SELECT t.assigned_team_id, t.status, t.resolved_at, t.resolution_due_at,
                (t.status IN ('OPEN','ASSIGNED','IN_PROGRESS','WAITING_FOR_CUSTOMER')) AS active,
                COALESCE(
                    (t.first_response_at IS NULL AND t.first_response_due_at <= :now)
                    OR (t.resolved_at IS NULL AND t.resolution_due_at <= :now),
                    FALSE
                ) AS overdue,
                COALESCE(
                    (t.first_response_at IS NULL AND t.first_response_warning_at <= :now
                        AND t.first_response_due_at > :now)
                    OR (t.resolved_at IS NULL AND t.resolution_warning_at <= :now
                        AND t.resolution_due_at > :now),
                    FALSE
                ) AS at_risk
            FROM tickets t
            WHERE t.tenant_id = :tenantId
              AND t.created_at >= :startAt
              AND t.created_at < :endAt
              AND (CAST(:teamId AS uuid) IS NULL OR t.assigned_team_id = CAST(:teamId AS uuid))
              AND (CAST(:priority AS text) IS NULL OR t.priority = CAST(:priority AS text))
        )
        SELECT *
        FROM (
            SELECT
                tm.id AS "teamId",
                tm.name AS "teamName",
                COUNT(s.status) AS "totalTickets",
                COUNT(s.status) FILTER (WHERE s.active) AS "activeTickets",
                COUNT(s.status) FILTER (WHERE s.active AND s.overdue) AS "breachedTickets",
                COUNT(s.status) FILTER (WHERE s.active AND s.at_risk AND NOT s.overdue) AS "atRiskTickets",
                COUNT(s.status) FILTER (
                    WHERE s.resolved_at IS NOT NULL AND s.resolution_due_at IS NOT NULL
                ) AS "resolutionCompleted",
                COUNT(s.status) FILTER (
                    WHERE s.resolved_at IS NOT NULL
                      AND s.resolution_due_at IS NOT NULL
                      AND s.resolved_at <= s.resolution_due_at
                ) AS "resolutionWithinSla"
            FROM teams tm
            LEFT JOIN scoped s ON s.assigned_team_id = tm.id
            WHERE tm.tenant_id = :tenantId
              AND (CAST(:teamId AS uuid) IS NULL OR tm.id = CAST(:teamId AS uuid))
            GROUP BY tm.id, tm.name

            UNION ALL

            SELECT
                CAST(NULL AS uuid) AS "teamId",
                'Sem equipe' AS "teamName",
                COUNT(*) AS "totalTickets",
                COUNT(*) FILTER (WHERE active) AS "activeTickets",
                COUNT(*) FILTER (WHERE active AND overdue) AS "breachedTickets",
                COUNT(*) FILTER (WHERE active AND at_risk AND NOT overdue) AS "atRiskTickets",
                COUNT(*) FILTER (
                    WHERE resolved_at IS NOT NULL AND resolution_due_at IS NOT NULL
                ) AS "resolutionCompleted",
                COUNT(*) FILTER (
                    WHERE resolved_at IS NOT NULL
                      AND resolution_due_at IS NOT NULL
                      AND resolved_at <= resolution_due_at
                ) AS "resolutionWithinSla"
            FROM scoped
            WHERE assigned_team_id IS NULL
              AND CAST(:teamId AS uuid) IS NULL
            HAVING COUNT(*) > 0
        ) metrics
        ORDER BY "totalTickets" DESC, "teamName" ASC
        """, nativeQuery = true)
    List<DashboardTeamProjection> teams(
            @Param("tenantId") UUID tenantId,
            @Param("startAt") Instant startAt,
            @Param("endAt") Instant endAt,
            @Param("now") Instant now,
            @Param("teamId") UUID teamId,
            @Param("priority") String priority
    );

    @Query(value = """
        WITH events AS (
            SELECT CAST((t.created_at AT TIME ZONE 'UTC') AS date) AS day,
                   CAST(1 AS bigint) AS created, CAST(0 AS bigint) AS resolved
            FROM tickets t
            WHERE t.tenant_id = :tenantId
              AND t.created_at >= :startAt AND t.created_at < :endAt
              AND (CAST(:teamId AS uuid) IS NULL OR t.assigned_team_id = CAST(:teamId AS uuid))
              AND (CAST(:priority AS text) IS NULL OR t.priority = CAST(:priority AS text))

            UNION ALL

            SELECT CAST((t.resolved_at AT TIME ZONE 'UTC') AS date) AS day,
                   CAST(0 AS bigint) AS created, CAST(1 AS bigint) AS resolved
            FROM tickets t
            WHERE t.tenant_id = :tenantId
              AND t.resolved_at >= :startAt AND t.resolved_at < :endAt
              AND (CAST(:teamId AS uuid) IS NULL OR t.assigned_team_id = CAST(:teamId AS uuid))
              AND (CAST(:priority AS text) IS NULL OR t.priority = CAST(:priority AS text))
        )
        SELECT
            TO_CHAR(days.day, 'YYYY-MM-DD') AS "day",
            CAST(COALESCE(SUM(e.created), 0) AS bigint) AS "createdTickets",
            CAST(COALESCE(SUM(e.resolved), 0) AS bigint) AS "resolvedTickets"
        FROM generate_series(
            CAST(:fromDate AS timestamp),
            CAST(:toDate AS timestamp),
            INTERVAL '1 day'
        ) AS days(day)
        LEFT JOIN events e ON e.day = CAST(days.day AS date)
        GROUP BY days.day
        ORDER BY days.day
        """, nativeQuery = true)
    List<DashboardDailyTrendProjection> trends(
            @Param("tenantId") UUID tenantId,
            @Param("startAt") Instant startAt,
            @Param("endAt") Instant endAt,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            @Param("teamId") UUID teamId,
            @Param("priority") String priority
    );
}
