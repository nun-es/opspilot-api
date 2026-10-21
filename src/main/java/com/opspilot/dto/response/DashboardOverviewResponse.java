package com.opspilot.dto.response;

import com.opspilot.enums.TicketPriority;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Schema(description = "Ticket volume and resolution SLA summary for the selected period")
public record DashboardOverviewResponse(
        @Schema(description = "Inclusive start date in UTC", format = "date", example = "2026-10-01") LocalDate from,
        @Schema(description = "Inclusive end date in UTC", format = "date", example = "2026-10-20") LocalDate to,
        @Schema(description = "Applied team filter", nullable = true) UUID teamId,
        @Schema(description = "Applied priority filter", nullable = true) TicketPriority priority,
        @Schema(description = "Tickets created during the period", example = "42") long totalTickets,
        @Schema(description = "Tickets currently in an active status", example = "18") long activeTickets,
        @Schema(description = "Active tickets inside an SLA warning window and not overdue", example = "4") long atRiskTickets,
        @Schema(description = "Active tickets with at least one overdue SLA obligation", example = "3") long breachedTickets,
        @Schema(description = "Resolved tickets with a resolution deadline", example = "20") long resolvedWithSla,
        @Schema(description = "Resolved tickets completed on or before the resolution deadline", example = "17") long resolvedWithinSla,
        @Schema(description = "Resolved within SLA / resolved with SLA, as a percentage with two decimal places; null when there are no eligible tickets", nullable = true, example = "85.00") BigDecimal resolutionSlaCompliancePercent
) {}
