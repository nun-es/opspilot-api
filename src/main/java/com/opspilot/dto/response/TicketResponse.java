package com.opspilot.dto.response;

import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketStatus;
import com.opspilot.enums.TicketType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

public record TicketResponse(
        UUID id,
        String title,
        String description,
        TicketType type,
        TicketPriority priority,
        TicketStatus status,
        UUID managedServiceId,
        UUID requesterId,
        UUID assignedUserId,
        UUID teamId,
        UUID slaPolicyId,
        Instant firstResponseDueAt,
        Instant firstResponseWarningAt,
        Instant firstResponseAt,
        Instant resolutionDueAt,
        Instant resolutionWarningAt,
        Instant resolvedAt,
        @Schema(
                description = "Description of the applied resolution; null while unresolved",
                example = "Restarted the payment worker and confirmed transaction processing"
        )
        String resolutionDescription,
        Instant closedAt,
        Instant createdAt,
        Instant updatedAt
) {
}
