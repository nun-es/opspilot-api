package com.opspilot.dto.response;

import com.opspilot.enums.TicketPriority;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record IncidentContainmentResponse(
        Instant calculatedAt,
        Summary summary,
        List<Priority> priorities,
        Hypothesis hypothesis,
        String analysisStatus,
        Instant analyzedAt,
        List<Recommendation> recommendations,
        String historicalEvidenceStatus
) {
    public record Summary(int relatedTickets, int slaAtRisk, int slaBreached,
                          int unassigned, int critical, Instant nextDueAt) {}
    public record Hypothesis(String status, String description) {}
    public record Priority(UUID ticketId, String title, TicketPriority ticketPriority,
                           String urgency, String slaState, Instant dueAt,
                           Long minutesRemaining, boolean unassigned, String reason) {}
    public record Evidence(UUID ticketId, String title, String kind, Double similarity) {}
    public record Recommendation(String title, String description, String reason,
                                 String uncertainty, List<Evidence> evidence) {}
}
