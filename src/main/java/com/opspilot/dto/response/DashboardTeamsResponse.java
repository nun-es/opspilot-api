package com.opspilot.dto.response;

import com.opspilot.enums.TicketPriority;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Schema(description = "Ticket and resolution SLA metrics grouped by current assigned team")
public record DashboardTeamsResponse(
        @Schema(description = "Inclusive start date in UTC", format = "date") LocalDate from,
        @Schema(description = "Inclusive end date in UTC", format = "date") LocalDate to,
        @Schema(description = "Applied team filter", nullable = true) UUID teamId,
        @Schema(description = "Applied priority filter", nullable = true) TicketPriority priority,
        @Schema(description = "Metrics for every tenant team, including teams with no matching tickets, plus an unassigned group when present") List<TeamMetrics> teams
) {
    @Schema(description = "Metrics for one team or the unassigned ticket group")
    public record TeamMetrics(
            @Schema(description = "Team identifier; null for the unassigned group", nullable = true) UUID teamId,
            @Schema(description = "Team name, or 'Sem equipe' for unassigned tickets") String teamName,
            @Schema(description = "Tickets currently assigned to the team and created during the period") long totalTickets,
            @Schema(description = "Tickets currently in an active status") long activeTickets,
            @Schema(description = "Active tickets inside an SLA warning window and not overdue") long atRiskTickets,
            @Schema(description = "Active tickets with at least one overdue SLA obligation") long breachedTickets,
            @Schema(description = "Resolved tickets with a resolution deadline") long resolutionCompleted,
            @Schema(description = "Resolutions completed on or before their deadline") long resolutionWithinSla,
            @Schema(description = "Resolution compliance percentage with two decimal places; null when no eligible resolution exists", nullable = true) BigDecimal resolutionCompliancePercent
    ) {}
}
