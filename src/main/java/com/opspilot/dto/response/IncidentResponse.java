package com.opspilot.dto.response;
import com.opspilot.enums.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
public record IncidentResponse(UUID id, String code, String title, String description, IncidentStatus status,
        IncidentSeverity severity, UUID serviceId, String serviceName, String correlationExplanation,
        int ticketCount, List<IncidentTicketResponse> tickets, Instant createdAt, Instant updatedAt,
        Instant confirmedAt, Instant resolvedAt, UUID confirmedById, String confirmedByName) {}
