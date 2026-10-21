package com.opspilot.service;

import com.opspilot.dto.response.DashboardOverviewResponse;
import com.opspilot.dto.response.DashboardSlaResponse;
import com.opspilot.dto.response.DashboardTeamsResponse;
import com.opspilot.dto.response.DashboardTrendsResponse;
import com.opspilot.enums.TicketPriority;
import com.opspilot.exception.TeamNotFoundException;
import com.opspilot.model.Team;
import com.opspilot.repository.DashboardQueryRepository;
import com.opspilot.repository.TeamRepository;
import com.opspilot.repository.projection.DashboardDailyTrendProjection;
import com.opspilot.repository.projection.DashboardOverviewProjection;
import com.opspilot.repository.projection.DashboardSlaProjection;
import com.opspilot.repository.projection.DashboardTeamProjection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DashboardServiceTest {

    @Mock
    private DashboardQueryRepository dashboardRepository;
    @Mock
    private TeamRepository teamRepository;
    @InjectMocks
    private DashboardService dashboardService;

    @Test
    void shouldConvertOverviewProjectionApplyFiltersAndRoundPercentage() {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        LocalDate from = LocalDate.of(2026, 9, 1);
        LocalDate to = LocalDate.of(2026, 9, 30);
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.of(mock(Team.class)));
        DashboardOverviewProjection projection = overviewProjection(8, 4, 2, 1, 3, 2);
        when(dashboardRepository.overview(
                eq(tenantId), eq(Instant.parse("2026-09-01T00:00:00Z")),
                eq(Instant.parse("2026-10-01T00:00:00Z")), any(Instant.class),
                eq(teamId), eq("HIGH")
        )).thenReturn(projection);

        DashboardOverviewResponse response = dashboardService.overview(
                tenantId, from, to, teamId, TicketPriority.HIGH
        );

        assertAll(
                () -> assertEquals(from, response.from()),
                () -> assertEquals(to, response.to()),
                () -> assertEquals(teamId, response.teamId()),
                () -> assertEquals(TicketPriority.HIGH, response.priority()),
                () -> assertEquals(8, response.totalTickets()),
                () -> assertEquals(4, response.activeTickets()),
                () -> assertEquals(2, response.atRiskTickets()),
                () -> assertEquals(1, response.breachedTickets()),
                () -> assertEquals(3, response.resolvedWithSla()),
                () -> assertEquals(2, response.resolvedWithinSla()),
                () -> assertEquals(new BigDecimal("66.67"), response.resolutionSlaCompliancePercent())
        );
    }

    @Test
    void shouldReturnNullComplianceWhenThereAreNoTicketsOrEligibleResolutions() {
        UUID tenantId = UUID.randomUUID();
        DashboardOverviewProjection projection = overviewProjection(0, 0, 0, 0, 0, 0);
        when(dashboardRepository.overview(
                eq(tenantId), any(Instant.class), any(Instant.class), any(Instant.class),
                isNull(), isNull()
        )).thenReturn(projection);

        DashboardOverviewResponse response = dashboardService.overview(
                tenantId, LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 1), null, null
        );

        assertEquals(0, response.totalTickets());
        assertNull(response.resolutionSlaCompliancePercent());
        verifyNoInteractions(teamRepository);
    }

    @Test
    void shouldCalculateFirstResponseAndResolutionPercentagesSeparately() {
        UUID tenantId = UUID.randomUUID();
        DashboardSlaProjection projection = slaProjection(6, 1, 3, 2, 4, 5);
        when(dashboardRepository.sla(
                eq(tenantId), any(Instant.class), any(Instant.class), any(Instant.class),
                isNull(), eq("CRITICAL")
        )).thenReturn(projection);

        DashboardSlaResponse response = dashboardService.sla(
                tenantId, LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 20),
                null, TicketPriority.CRITICAL
        );

        assertAll(
                () -> assertEquals(new BigDecimal("16.67"), response.firstResponseCompliancePercent()),
                () -> assertEquals(new BigDecimal("66.67"), response.resolutionCompliancePercent()),
                () -> assertEquals(4, response.firstResponseOverdue()),
                () -> assertEquals(5, response.resolutionOverdue())
        );
    }

    @Test
    void shouldReturnNullForBothSlaPercentagesWhenDenominatorsAreZero() {
        UUID tenantId = UUID.randomUUID();
        DashboardSlaProjection projection = slaProjection(0, 0, 0, 0, 0, 0);
        when(dashboardRepository.sla(
                eq(tenantId), any(Instant.class), any(Instant.class), any(Instant.class),
                isNull(), isNull()
        )).thenReturn(projection);

        DashboardSlaResponse response = dashboardService.sla(
                tenantId, LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 2), null, null
        );

        assertNull(response.firstResponseCompliancePercent());
        assertNull(response.resolutionCompliancePercent());
    }

    @Test
    void shouldConvertEveryTeamProjectionAndCalculateEachPercentage() {
        UUID tenantId = UUID.randomUUID();
        DashboardTeamProjection platform = teamProjection(UUID.randomUUID(), "Platform", 5, 2, 1, 1, 3, 1);
        DashboardTeamProjection empty = teamProjection(UUID.randomUUID(), "Empty", 0, 0, 0, 0, 0, 0);
        when(dashboardRepository.teams(
                eq(tenantId), any(Instant.class), any(Instant.class), any(Instant.class),
                isNull(), isNull()
        )).thenReturn(List.of(platform, empty));

        DashboardTeamsResponse response = dashboardService.teams(
                tenantId, LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 20), null, null
        );

        assertEquals(2, response.teams().size());
        assertEquals(new BigDecimal("33.33"), response.teams().getFirst().resolutionCompliancePercent());
        assertNull(response.teams().get(1).resolutionCompliancePercent());
        assertEquals("Empty", response.teams().get(1).teamName());
    }

    @Test
    void shouldConvertDailyTrendProjectionInRepositoryOrder() {
        UUID tenantId = UUID.randomUUID();
        DashboardDailyTrendProjection first = trendProjection("2026-09-30", 2, 1);
        DashboardDailyTrendProjection second = trendProjection("2026-10-01", 0, 3);
        when(dashboardRepository.trends(
                eq(tenantId), eq(Instant.parse("2026-09-30T00:00:00Z")),
                eq(Instant.parse("2026-10-02T00:00:00Z")),
                eq(LocalDate.of(2026, 9, 30)), eq(LocalDate.of(2026, 10, 1)),
                isNull(), isNull()
        )).thenReturn(List.of(first, second));

        DashboardTrendsResponse response = dashboardService.trends(
                tenantId, LocalDate.of(2026, 9, 30), LocalDate.of(2026, 10, 1), null, null
        );

        assertEquals(List.of(LocalDate.of(2026, 9, 30), LocalDate.of(2026, 10, 1)),
                response.days().stream().map(DashboardTrendsResponse.DailyTrend::day).toList());
        assertEquals(3, response.days().get(1).resolvedTickets());
    }

    @Test
    void shouldDefaultToLastThirtyUtcCalendarDaysAndPassNullOptionalFilters() {
        UUID tenantId = UUID.randomUUID();
        LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);
        DashboardOverviewProjection projection = overviewProjection(0, 0, 0, 0, 0, 0);
        when(dashboardRepository.overview(
                eq(tenantId), any(Instant.class), any(Instant.class), any(Instant.class),
                isNull(), isNull()
        )).thenReturn(projection);

        DashboardOverviewResponse response = dashboardService.overview(tenantId, null, null, null, null);

        assertEquals(todayUtc, response.to());
        assertEquals(todayUtc.minusDays(29), response.from());
        verify(dashboardRepository).overview(
                eq(tenantId),
                eq(todayUtc.minusDays(29).atStartOfDay().toInstant(ZoneOffset.UTC)),
                eq(todayUtc.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC)),
                any(Instant.class), isNull(), isNull()
        );
    }

    @Test
    void shouldRejectInvertedAndLongerThan366DayRangesBeforeQuerying() {
        UUID tenantId = UUID.randomUUID();

        assertThrows(IllegalArgumentException.class, () -> dashboardService.overview(
                tenantId, LocalDate.of(2026, 10, 2), LocalDate.of(2026, 10, 1), null, null
        ));
        assertThrows(IllegalArgumentException.class, () -> dashboardService.sla(
                tenantId, LocalDate.of(2025, 10, 20), LocalDate.of(2026, 10, 21), null, null
        ));

        verifyNoInteractions(dashboardRepository, teamRepository);
    }

    @Test
    void shouldRejectUnknownOrCrossTenantTeamWithoutExecutingDashboardQuery() {
        UUID tenantId = UUID.randomUUID();
        UUID foreignTeamId = UUID.randomUUID();
        when(teamRepository.findByIdAndTenantId(foreignTeamId, tenantId)).thenReturn(Optional.empty());

        assertThrows(TeamNotFoundException.class, () -> dashboardService.teams(
                tenantId, LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 20), foreignTeamId, null
        ));

        verify(teamRepository).findByIdAndTenantId(foreignTeamId, tenantId);
        verifyNoInteractions(dashboardRepository);
    }

    private DashboardOverviewProjection overviewProjection(
            long total, long active, long atRisk, long breached, long resolved, long within
    ) {
        DashboardOverviewProjection projection = mock(DashboardOverviewProjection.class);
        when(projection.getTotalTickets()).thenReturn(total);
        when(projection.getActiveTickets()).thenReturn(active);
        when(projection.getAtRiskTickets()).thenReturn(atRisk);
        when(projection.getBreachedTickets()).thenReturn(breached);
        when(projection.getResolvedWithSla()).thenReturn(resolved);
        when(projection.getResolvedWithinSla()).thenReturn(within);
        return projection;
    }

    private DashboardSlaProjection slaProjection(
            long firstCompleted, long firstWithin, long resolutionCompleted, long resolutionWithin,
            long firstOverdue, long resolutionOverdue
    ) {
        DashboardSlaProjection projection = mock(DashboardSlaProjection.class);
        when(projection.getFirstResponseCompleted()).thenReturn(firstCompleted);
        when(projection.getFirstResponseWithinSla()).thenReturn(firstWithin);
        when(projection.getResolutionCompleted()).thenReturn(resolutionCompleted);
        when(projection.getResolutionWithinSla()).thenReturn(resolutionWithin);
        when(projection.getFirstResponseOverdue()).thenReturn(firstOverdue);
        when(projection.getResolutionOverdue()).thenReturn(resolutionOverdue);
        return projection;
    }

    private DashboardTeamProjection teamProjection(
            UUID id, String name, long total, long active, long atRisk, long breached,
            long resolutionCompleted, long resolutionWithin
    ) {
        DashboardTeamProjection projection = mock(DashboardTeamProjection.class);
        when(projection.getTeamId()).thenReturn(id);
        when(projection.getTeamName()).thenReturn(name);
        when(projection.getTotalTickets()).thenReturn(total);
        when(projection.getActiveTickets()).thenReturn(active);
        when(projection.getAtRiskTickets()).thenReturn(atRisk);
        when(projection.getBreachedTickets()).thenReturn(breached);
        when(projection.getResolutionCompleted()).thenReturn(resolutionCompleted);
        when(projection.getResolutionWithinSla()).thenReturn(resolutionWithin);
        return projection;
    }

    private DashboardDailyTrendProjection trendProjection(String day, long created, long resolved) {
        DashboardDailyTrendProjection projection = mock(DashboardDailyTrendProjection.class);
        when(projection.getDay()).thenReturn(day);
        when(projection.getCreatedTickets()).thenReturn(created);
        when(projection.getResolvedTickets()).thenReturn(resolved);
        return projection;
    }
}
