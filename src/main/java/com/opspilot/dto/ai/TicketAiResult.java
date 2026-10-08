package com.opspilot.dto.ai;

import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;

import java.util.List;
import java.util.UUID;

public record TicketAiResult(
        TicketPriority suggestedPriority,
        TicketType suggestedType,
        UUID suggestedTeamId,
        List<String> suggestedActions,
        String summary,
        String reason
) {
}
