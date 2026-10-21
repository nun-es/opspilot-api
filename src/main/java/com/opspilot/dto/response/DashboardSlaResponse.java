package com.opspilot.dto.response;

import com.opspilot.enums.TicketPriority;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Schema(description = "First-response and resolution SLA compliance for the selected ticket cohort")
public record DashboardSlaResponse(
        @Schema(description = "Inclusive start date in UTC", format = "date") LocalDate from,
        @Schema(description = "Inclusive end date in UTC", format = "date") LocalDate to,
        @Schema(description = "Applied team filter", nullable = true) UUID teamId,
        @Schema(description = "Applied priority filter", nullable = true) TicketPriority priority,
        @Schema(description = "Completed first-response obligations with a deadline") long firstResponseCompleted,
        @Schema(description = "First responses completed on or before their deadline") long firstResponseWithinSla,
        @Schema(description = "First responses within SLA / completed first responses, with two decimal places; null when none are completed", nullable = true, example = "92.50") BigDecimal firstResponseCompliancePercent,
        @Schema(description = "Completed resolution obligations with a deadline") long resolutionCompleted,
        @Schema(description = "Resolutions completed on or before their deadline") long resolutionWithinSla,
        @Schema(description = "Resolutions within SLA / completed resolutions, with two decimal places; null when none are completed", nullable = true, example = "87.50") BigDecimal resolutionCompliancePercent,
        @Schema(description = "Active tickets whose first response is still pending after its deadline") long firstResponseOverdue,
        @Schema(description = "Active tickets whose resolution is still pending after its deadline") long resolutionOverdue
) {}
