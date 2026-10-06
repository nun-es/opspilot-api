package com.opspilot.dto.response;

import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketStatus;
import com.opspilot.enums.TicketType;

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
        Instant firstResponseAt,
        Instant resolutionDueAt,
        Instant resolvedAt,
        Instant closedAt,
        Instant createdAt,
        Instant updatedAt
) {
}
