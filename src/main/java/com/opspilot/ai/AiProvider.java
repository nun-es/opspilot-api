package com.opspilot.ai;

import com.opspilot.dto.ai.AiTeamOption;
import com.opspilot.dto.ai.SimilarTicketContext;
import com.opspilot.dto.ai.TicketAiResult;

import java.util.List;

public interface AiProvider {

    TicketAiResult analyzeTicket(
            String title,
            String description,
            String managedServiceName,
            List<AiTeamOption> availableTeams,
            List<SimilarTicketContext> similarTickets
    );
}
