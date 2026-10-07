package com.opspilot.ai;

import com.opspilot.dto.ai.TicketAiResult;

public interface AiProvider {

    TicketAiResult analyzeTicket(
            String title,
            String description,
            String managedServiceName
    );
}
