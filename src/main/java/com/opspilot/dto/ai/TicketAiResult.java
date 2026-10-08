package com.opspilot.dto.ai;

import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;

import java.util.UUID;

public record TicketAiResult(
        TicketPriority suggestedPriority,
        TicketType suggestedType,
        UUID suggestedTeamId,
        String summary,
        String reason
) {
}
