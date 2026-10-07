package com.opspilot.dto.ai;

import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;

public record TicketAiResult(
        TicketPriority suggestedPriority,
        TicketType suggestedType,
        String summary,
        String reason
) {
}
