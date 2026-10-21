package com.opspilot.dto.response;

import com.opspilot.enums.TicketPriority;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Schema(description = "Daily ticket creation and resolution trend in UTC")
public record DashboardTrendsResponse(
        @Schema(description = "Inclusive start date in UTC", format = "date") LocalDate from,
        @Schema(description = "Inclusive end date in UTC", format = "date") LocalDate to,
        @Schema(description = "Applied team filter", nullable = true) UUID teamId,
        @Schema(description = "Applied priority filter", nullable = true) TicketPriority priority,
        @Schema(description = "One entry for every calendar day in the period, including days with zero events") List<DailyTrend> days
) {
    @Schema(description = "Ticket activity for one UTC calendar day")
    public record DailyTrend(
            @Schema(description = "UTC calendar day", format = "date") LocalDate day,
            @Schema(description = "Tickets created on this day") long createdTickets,
            @Schema(description = "Tickets resolved on this day, regardless of creation date") long resolvedTickets
    ) {}
}
