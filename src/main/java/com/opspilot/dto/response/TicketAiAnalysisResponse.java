package com.opspilot.dto.response;

import com.opspilot.enums.AiAnalysisStatus;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;

import java.time.Instant;
import java.util.UUID;

public record TicketAiAnalysisResponse(
        UUID id,
        UUID ticketId,
        TicketPriority suggestedPriority,
        TicketType suggestedType,
        String summary,
        String reason,
        AiAnalysisStatus status,
        String modelName,
        Instant createdAt,
        Instant updatedAt
) {
}