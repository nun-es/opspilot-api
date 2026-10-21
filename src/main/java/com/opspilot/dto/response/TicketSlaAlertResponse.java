package com.opspilot.dto.response;

import com.opspilot.model.TicketSlaAlert.Kind;
import com.opspilot.model.TicketSlaAlert.Status;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

@Schema(description = "Persisted SLA notification for a ticket")
public record TicketSlaAlertResponse(
        @Schema(description = "SLA alert identifier") UUID id,
        @Schema(description = "Ticket identifier") UUID ticketId,
        @Schema(description = "Current notification recipient identifier") UUID recipientUserId,
        @Schema(description = "Current notification recipient name") String recipientName,
        @Schema(description = "SLA obligation and alert stage") Kind kind,
        @Schema(description = "Notification processing status") Status status,
        @Schema(description = "SLA deadline", format = "date-time") Instant dueAt,
        @Schema(description = "Alert creation time", format = "date-time") Instant createdAt,
        @Schema(description = "Successful delivery time", format = "date-time") Instant deliveredAt,
        @Schema(description = "Final processing failure time", format = "date-time") Instant failedAt
) {
}
