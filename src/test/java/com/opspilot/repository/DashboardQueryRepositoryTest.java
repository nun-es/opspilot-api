package com.opspilot.repository;

import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.model.Team;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.User;
import com.opspilot.repository.projection.DashboardDailyTrendProjection;
import com.opspilot.repository.projection.DashboardOverviewProjection;
import com.opspilot.repository.projection.DashboardSlaProjection;
import com.opspilot.repository.projection.DashboardTeamProjection;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@Testcontainers
class DashboardQueryRepositoryTest extends PostgresIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-10-20T12:00:00Z");
    private static final Instant START = Instant.parse("2026-10-01T00:00:00Z");
    private static final Instant END = Instant.parse("2026-11-01T00:00:00Z");

    @Autowired
    private DashboardQueryRepository dashboardRepository;
    @Autowired
    private TenantRepository tenantRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private TeamRepository teamRepository;
    @Autowired
    private TicketRepository ticketRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private EntityManager entityManager;

    @Test
    void overviewShouldCountTicketMetricsOnceAndIsolateTenantAndFilters() {
        Fixture tenant = fixture("overview");
        Fixture foreignTenant = fixture("overview-foreign");

        insertTicket(tenant, tenant.primary(), TicketPriority.HIGH, "OPEN", at("2026-10-02T10:00:00Z"),
                at("2026-10-21T12:00:00Z"), null, at("2026-10-19T12:00:00Z"),
                at("2026-10-22T12:00:00Z"), at("2026-10-19T12:00:00Z"), null);
        insertTicket(tenant, tenant.primary(), TicketPriority.HIGH, "IN_PROGRESS", at("2026-10-03T10:00:00Z"),
                at("2026-10-20T11:00:00Z"), null, at("2026-10-19T00:00:00Z"),
                at("2026-10-20T10:00:00Z"), at("2026-10-19T00:00:00Z"), null);
        insertTicket(tenant, tenant.primary(), TicketPriority.HIGH, "RESOLVED", at("2026-10-04T10:00:00Z"),
                null, null, null, at("2026-10-10T12:00:00Z"), null, at("2026-10-10T11:00:00Z"));
        insertTicket(tenant, tenant.secondary(), TicketPriority.LOW, "RESOLVED", at("2026-10-05T10:00:00Z"),
                null, null, null, at("2026-10-10T12:00:00Z"), null, at("2026-10-10T13:00:00Z"));
        insertTicket(tenant, tenant.secondary(), TicketPriority.LOW, "CANCELLED", at("2026-10-06T10:00:00Z"),
                at("2026-10-01T00:00:00Z"), null, null,
                at("2026-10-01T00:00:00Z"), null, null);
        insertTicket(tenant, null, TicketPriority.MEDIUM, "ASSIGNED", at("2026-10-07T10:00:00Z"),
                null, null, null, null, null, null);
        insertTicket(tenant, tenant.primary(), TicketPriority.HIGH, "OPEN", at("2026-09-30T23:59:59Z"),
                at("2026-10-01T00:00:00Z"), null, null, null, null, null);
        insertTicket(foreignTenant, foreignTenant.primary(), TicketPriority.HIGH, "OPEN", at("2026-10-02T10:00:00Z"),
                at("2026-10-01T00:00:00Z"), null, null, null, null, null);
        entityManager.clear();

        DashboardOverviewProjection result = dashboardRepository.overview(
                tenant.tenant().getId(), START, END, NOW, null, null
        );

        assertAll(
                () -> assertEquals(6, result.getTotalTickets()),
                () -> assertEquals(3, result.getActiveTickets()),
                () -> assertEquals(1, result.getAtRiskTickets()),
                () -> assertEquals(1, result.getBreachedTickets()),
                () -> assertEquals(2, result.getResolvedWithSla()),
                () -> assertEquals(1, result.getResolvedWithinSla())
        );

        DashboardOverviewProjection filtered = dashboardRepository.overview(
                tenant.tenant().getId(), START, END, NOW, tenant.primary().getId(), "HIGH"
        );
        assertEquals(3, filtered.getTotalTickets());
        assertEquals(2, filtered.getActiveTickets());
        assertEquals(1, filtered.getAtRiskTickets());
        assertEquals(1, filtered.getBreachedTickets());
    }

    @Test
    void slaShouldSeparateCompletedAndPendingFirstResponseAndResolutionObligations() {
        Fixture tenant = fixture("sla");
        Fixture foreignTenant = fixture("sla-foreign");

        insertTicket(tenant, tenant.primary(), TicketPriority.HIGH, "RESOLVED", at("2026-10-02T10:00:00Z"),
                at("2026-10-02T11:00:00Z"), at("2026-10-02T10:30:00Z"), null,
                at("2026-10-02T14:00:00Z"), null, at("2026-10-02T13:00:00Z"));
        insertTicket(tenant, tenant.primary(), TicketPriority.HIGH, "RESOLVED", at("2026-10-03T10:00:00Z"),
                at("2026-10-03T11:00:00Z"), at("2026-10-03T11:01:00Z"), null,
                at("2026-10-03T14:00:00Z"), null, at("2026-10-03T14:01:00Z"));
        insertTicket(tenant, tenant.primary(), TicketPriority.MEDIUM, "IN_PROGRESS", at("2026-10-04T10:00:00Z"),
                at("2026-10-04T11:00:00Z"), at("2026-10-04T10:30:00Z"), null,
                at("2026-10-20T11:00:00Z"), null, null);
        insertTicket(tenant, tenant.primary(), TicketPriority.LOW, "OPEN", at("2026-10-05T10:00:00Z"),
                null, null, null, null, null, null);
        insertTicket(tenant, tenant.secondary(), TicketPriority.CRITICAL, "ASSIGNED", at("2026-10-06T10:00:00Z"),
                at("2026-10-20T11:00:00Z"), null, null,
                at("2026-10-20T10:00:00Z"), null, null);
        insertTicket(tenant, tenant.secondary(), TicketPriority.CRITICAL, "CANCELLED", at("2026-10-07T10:00:00Z"),
                at("2026-10-20T11:00:00Z"), null, null,
                at("2026-10-20T10:00:00Z"), null, null);
        insertTicket(foreignTenant, foreignTenant.primary(), TicketPriority.HIGH, "OPEN", at("2026-10-02T10:00:00Z"),
                at("2026-10-01T00:00:00Z"), null, null,
                at("2026-10-01T00:00:00Z"), null, null);
        entityManager.clear();

        DashboardSlaProjection result = dashboardRepository.sla(
                tenant.tenant().getId(), START, END, NOW, null, null
        );

        assertAll(
                () -> assertEquals(3, result.getFirstResponseCompleted()),
                () -> assertEquals(2, result.getFirstResponseWithinSla()),
                () -> assertEquals(2, result.getResolutionCompleted()),
                () -> assertEquals(1, result.getResolutionWithinSla()),
                () -> assertEquals(1, result.getFirstResponseOverdue()),
                () -> assertEquals(2, result.getResolutionOverdue())
        );
    }

    @Test
    void teamsShouldIncludeEmptyAndUnassignedGroupsAndRespectTenantTeamAndPriorityFilters() {
        Fixture tenant = fixture("teams");
        Fixture foreignTenant = fixture("teams-foreign");

        insertTicket(tenant, tenant.primary(), TicketPriority.HIGH, "RESOLVED", at("2026-10-02T10:00:00Z"),
                null, null, null, at("2026-10-02T14:00:00Z"), null, at("2026-10-02T13:00:00Z"));
        insertTicket(tenant, tenant.primary(), TicketPriority.HIGH, "OPEN", at("2026-10-03T10:00:00Z"),
                at("2026-10-21T12:00:00Z"), null, at("2026-10-19T12:00:00Z"),
                null, null, null);
        insertTicket(tenant, tenant.secondary(), TicketPriority.LOW, "IN_PROGRESS", at("2026-10-04T10:00:00Z"),
                at("2026-10-20T11:00:00Z"), null, null,
                null, null, null);
        insertTicket(tenant, null, TicketPriority.HIGH, "ASSIGNED", at("2026-10-05T10:00:00Z"),
                null, null, null, null, null, null);
        insertTicket(foreignTenant, foreignTenant.primary(), TicketPriority.HIGH, "OPEN", at("2026-10-02T10:00:00Z"),
                null, null, null, null, null, null);
        entityManager.clear();

        List<DashboardTeamProjection> rows = dashboardRepository.teams(
                tenant.tenant().getId(), START, END, NOW, null, null
        );
        Map<String, DashboardTeamProjection> byName = rows.stream()
                .collect(Collectors.toMap(DashboardTeamProjection::getTeamName, Function.identity()));

        assertEquals(4, rows.size());
        assertAll(
                () -> assertEquals(2, byName.get("Primary").getTotalTickets()),
                () -> assertEquals(1, byName.get("Primary").getActiveTickets()),
                () -> assertEquals(1, byName.get("Primary").getAtRiskTickets()),
                () -> assertEquals(1, byName.get("Primary").getResolutionCompleted()),
                () -> assertEquals(1, byName.get("Primary").getResolutionWithinSla()),
                () -> assertEquals(1, byName.get("Secondary").getBreachedTickets()),
                () -> assertEquals(0, byName.get("Empty").getTotalTickets()),
                () -> assertNull(byName.get("Sem equipe").getTeamId()),
                () -> assertEquals(1, byName.get("Sem equipe").getTotalTickets())
        );

        List<DashboardTeamProjection> highPriority = dashboardRepository.teams(
                tenant.tenant().getId(), START, END, NOW, null, "HIGH"
        );
        Map<String, Long> highTotals = highPriority.stream().collect(Collectors.toMap(
                DashboardTeamProjection::getTeamName, DashboardTeamProjection::getTotalTickets));
        assertEquals(Map.of("Primary", 2L, "Secondary", 0L, "Empty", 0L, "Sem equipe", 1L), highTotals);

        List<DashboardTeamProjection> emptyTeam = dashboardRepository.teams(
                tenant.tenant().getId(), START, END, NOW, tenant.empty().getId(), null
        );
        assertEquals(1, emptyTeam.size());
        assertEquals(tenant.empty().getId(), emptyTeam.getFirst().getTeamId());
        assertEquals(0, emptyTeam.getFirst().getTotalTickets());
        assertTrue(emptyTeam.stream().noneMatch(row -> "Sem equipe".equals(row.getTeamName())));
    }

    @Test
    void trendsShouldUseUtcDaysFillGapsCrossMonthsAndApplyFiltersConsistently() {
        Fixture tenant = fixture("trends");
        Fixture foreignTenant = fixture("trends-foreign");

        insertTicket(tenant, tenant.primary(), TicketPriority.HIGH, "RESOLVED", at("2026-09-30T23:59:59Z"),
                null, null, null, null, null, at("2026-10-02T00:00:00Z"));
        insertTicket(tenant, tenant.primary(), TicketPriority.HIGH, "OPEN", at("2026-10-01T00:00:00Z"),
                null, null, null, null, null, null);
        insertTicket(tenant, tenant.secondary(), TicketPriority.LOW, "RESOLVED", at("2026-10-03T23:59:59Z"),
                null, null, null, null, null, at("2026-10-03T23:59:59Z"));
        insertTicket(tenant, tenant.primary(), TicketPriority.HIGH, "RESOLVED", at("2026-09-01T00:00:00Z"),
                null, null, null, null, null, at("2026-10-01T23:59:59Z"));
        insertTicket(tenant, tenant.primary(), TicketPriority.HIGH, "OPEN", at("2026-10-05T00:00:00Z"),
                null, null, null, null, null, null);
        insertTicket(foreignTenant, foreignTenant.primary(), TicketPriority.HIGH, "RESOLVED", at("2026-10-01T10:00:00Z"),
                null, null, null, null, null, at("2026-10-02T10:00:00Z"));
        entityManager.clear();

        Instant start = at("2026-09-30T00:00:00Z");
        Instant end = at("2026-10-05T00:00:00Z");
        LocalDate from = LocalDate.of(2026, 9, 30);
        LocalDate to = LocalDate.of(2026, 10, 4);
        List<DashboardDailyTrendProjection> rows = dashboardRepository.trends(
                tenant.tenant().getId(), start, end, from, to, null, null
        );

        assertEquals(List.of("2026-09-30", "2026-10-01", "2026-10-02", "2026-10-03", "2026-10-04"),
                rows.stream().map(DashboardDailyTrendProjection::getDay).toList());
        assertEquals(List.of(1L, 1L, 0L, 1L, 0L),
                rows.stream().map(DashboardDailyTrendProjection::getCreatedTickets).toList());
        assertEquals(List.of(0L, 1L, 1L, 1L, 0L),
                rows.stream().map(DashboardDailyTrendProjection::getResolvedTickets).toList());

        List<DashboardDailyTrendProjection> filtered = dashboardRepository.trends(
                tenant.tenant().getId(), start, end, from, to,
                tenant.primary().getId(), "HIGH"
        );
        assertEquals(List.of(1L, 1L, 0L, 0L, 0L),
                filtered.stream().map(DashboardDailyTrendProjection::getCreatedTickets).toList());
        assertEquals(List.of(0L, 1L, 1L, 0L, 0L),
                filtered.stream().map(DashboardDailyTrendProjection::getResolvedTickets).toList());
    }

    private Fixture fixture(String suffix) {
        String unique = suffix + "-" + UUID.randomUUID();
        Tenant tenant = tenantRepository.saveAndFlush(new Tenant("Tenant " + suffix, unique));
        User requester = userRepository.saveAndFlush(new User(
                tenant, "Requester", unique + "@example.com", "hash", UserStatus.ACTIVE
        ));
        Team primary = teamRepository.saveAndFlush(new Team(tenant, "Primary", null));
        Team secondary = teamRepository.saveAndFlush(new Team(tenant, "Secondary", null));
        Team empty = teamRepository.saveAndFlush(new Team(tenant, "Empty", null));
        return new Fixture(tenant, requester, primary, secondary, empty);
    }

    private UUID insertTicket(
            Fixture fixture,
            Team team,
            TicketPriority priority,
            String status,
            Instant createdAt,
            Instant firstResponseDueAt,
            Instant firstResponseAt,
            Instant firstResponseWarningAt,
            Instant resolutionDueAt,
            Instant resolutionWarningAt,
            Instant resolvedAt
    ) {
        Ticket ticket = new Ticket(
                fixture.requester(), "Dashboard ticket", "Dashboard repository test",
                TicketType.INCIDENT, priority
        );
        if (team != null) {
            ticket.assignTo(team);
        }
        ticket = ticketRepository.saveAndFlush(ticket);
        jdbcTemplate.update("""
                UPDATE tickets
                SET status = ?, created_at = ?, updated_at = ?,
                    first_response_due_at = ?, first_response_at = ?, first_response_warning_at = ?,
                    resolution_due_at = ?, resolution_warning_at = ?, resolved_at = ?
                WHERE id = ?
                """,
                status, timestamp(createdAt), timestamp(createdAt),
                timestamp(firstResponseDueAt), timestamp(firstResponseAt), timestamp(firstResponseWarningAt),
                timestamp(resolutionDueAt), timestamp(resolutionWarningAt), timestamp(resolvedAt), ticket.getId());
        return ticket.getId();
    }

    private Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }

    private Instant at(String value) {
        return Instant.parse(value);
    }

    private record Fixture(Tenant tenant, User requester, Team primary, Team secondary, Team empty) {
    }
}
