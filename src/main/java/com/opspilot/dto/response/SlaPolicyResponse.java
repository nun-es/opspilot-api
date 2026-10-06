package com.opspilot.dto.response;

import com.opspilot.enums.TicketPriority;

import java.time.Instant;
import java.util.UUID;

public record SlaPolicyResponse(
        UUID id,
        UUID managedServiceId,
        String name,
        TicketPriority priority,
        int firstResponseMinutes,
        int resolutionMinutes,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
}
