package com.opspilot.dto.response;

import java.time.Instant;
import java.util.UUID;

public record TicketHistoryResponse(
        UUID id,
        String action,
        String fieldName,
        String oldValue,
        String newValue,
        UUID userId,
        String userName,
        Instant createdAt
) {
}