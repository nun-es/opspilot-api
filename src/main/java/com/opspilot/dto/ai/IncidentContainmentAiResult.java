package com.opspilot.dto.ai;

import java.util.List;
import java.util.UUID;

public record IncidentContainmentAiResult(List<Action> actions) {
    public record Action(String title, String description, String reason,
                         String uncertainty, List<UUID> evidenceTicketIds) {}
}
