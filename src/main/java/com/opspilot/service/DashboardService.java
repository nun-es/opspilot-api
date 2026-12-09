package com.opspilot.service;

import com.opspilot.dto.response.DashboardOverviewResponse;
import com.opspilot.dto.response.DashboardSlaResponse;
import com.opspilot.dto.response.DashboardTeamsResponse;
import com.opspilot.dto.response.DashboardTrendsResponse;
import com.opspilot.enums.TicketPriority;
import com.opspilot.exception.InvalidDashboardFilterException;
import com.opspilot.exception.TeamNotFoundException;
import com.opspilot.repository.DashboardQueryRepository;
import com.opspilot.repository.TeamRepository;
import com.opspilot.repository.projection.DashboardOverviewProjection;
import com.opspilot.repository.projection.DashboardSlaProjection;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DashboardService {

    private final DashboardQueryRepository dashboardRepository;
    private final TeamRepository teamRepository;

    private static BigDecimal percentage(long numerator, long denominator) {
        if (denominator == 0) {
            return null; // No eligible observations; do not claim 0% compliance.
        }
        return BigDecimal.valueOf(numerator).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(denominator), 2, RoundingMode.HALF_UP);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public DashboardOverviewResponse overview(UUID tenantId, LocalDate from, LocalDate to, UUID teamId, TicketPriority priority) {
        Filter f = resolve(tenantId, from, to, teamId);
        DashboardOverviewProjection p = dashboardRepository.overview(
                tenantId, f.startAt(), f.endAt(), Instant.now(), teamId, priority == null ? null : priority.name());
        return new DashboardOverviewResponse(f.from(), f.to(), teamId, priority,
                p.getTotalTickets(), p.getActiveTickets(), p.getAtRiskTickets(), p.getBreachedTickets(),
                p.getResolvedWithSla(), p.getResolvedWithinSla(),
                percentage(p.getResolvedWithinSla(), p.getResolvedWithSla()));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public DashboardSlaResponse sla(UUID tenantId, LocalDate from, LocalDate to, UUID teamId, TicketPriority priority) {
        Filter f = resolve(tenantId, from, to, teamId);
        DashboardSlaProjection p = dashboardRepository.sla(
                tenantId, f.startAt(), f.endAt(), Instant.now(), teamId, priority == null ? null : priority.name());
        return new DashboardSlaResponse(f.from(), f.to(), teamId, priority,
                p.getFirstResponseCompleted(), p.getFirstResponseWithinSla(),
                percentage(p.getFirstResponseWithinSla(), p.getFirstResponseCompleted()),
                p.getResolutionCompleted(), p.getResolutionWithinSla(),
                percentage(p.getResolutionWithinSla(), p.getResolutionCompleted()),
                p.getFirstResponseOverdue(), p.getResolutionOverdue());
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public DashboardTeamsResponse teams(UUID tenantId, LocalDate from, LocalDate to, UUID teamId, TicketPriority priority) {
        Filter f = resolve(tenantId, from, to, teamId);
        var rows = dashboardRepository.teams(tenantId, f.startAt(), f.endAt(), Instant.now(), teamId, priority == null ? null : priority.name())
                .stream()
                .map(p -> new DashboardTeamsResponse.TeamMetrics(
                        p.getTeamId(), p.getTeamName(), p.getTotalTickets(), p.getActiveTickets(),
                        p.getAtRiskTickets(), p.getBreachedTickets(), p.getResolutionCompleted(),
                        p.getResolutionWithinSla(),
                        percentage(p.getResolutionWithinSla(), p.getResolutionCompleted())
                ))
                .toList();
        return new DashboardTeamsResponse(f.from(), f.to(), teamId, priority, rows);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public DashboardTrendsResponse trends(UUID tenantId, LocalDate from, LocalDate to, UUID teamId, TicketPriority priority) {
        Filter f = resolve(tenantId, from, to, teamId);
        var days = dashboardRepository.trends(
                        tenantId, f.startAt(), f.endAt(), f.from(), f.to(), teamId, priority == null ? null : priority.name())
                .stream()
                .map(p -> new DashboardTrendsResponse.DailyTrend(
                        LocalDate.parse(p.getDay()), p.getCreatedTickets(), p.getResolvedTickets()
                ))
                .toList();
        return new DashboardTrendsResponse(f.from(), f.to(), teamId, priority, days);
    }

    private Filter resolve(UUID tenantId, LocalDate from, LocalDate to, UUID teamId) {
        LocalDate finalTo = to == null ? LocalDate.now(ZoneOffset.UTC) : to;
        LocalDate finalFrom = from == null ? finalTo.minusDays(29) : from;
        if (finalFrom.isAfter(finalTo) || ChronoUnit.DAYS.between(finalFrom, finalTo) >= 366) {
            throw new InvalidDashboardFilterException("Invalid date range: use from <= to and up to 366 days");
        }
        if (teamId != null) {
            teamRepository.findByIdAndTenantId(teamId, tenantId)
                    .orElseThrow(TeamNotFoundException::new);
        }
        return new Filter(finalFrom, finalTo,
                finalFrom.atStartOfDay().toInstant(ZoneOffset.UTC),
                finalTo.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC));
    }

    private record Filter(LocalDate from, LocalDate to, Instant startAt, Instant endAt) {
    }
}
