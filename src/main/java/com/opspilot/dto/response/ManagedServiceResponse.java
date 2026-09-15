package com.opspilot.dto.response;

import com.opspilot.enums.ServiceStatus;

import java.time.Instant;
import java.util.UUID;

public record ManagedServiceResponse(
        UUID id,
        String name,
        String description,
        ServiceStatus status,
        Instant createdAt,
        Instant updatedAt
) {
}
