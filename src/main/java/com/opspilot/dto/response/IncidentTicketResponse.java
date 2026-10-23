package com.opspilot.dto.response;
import com.opspilot.enums.*;
import java.time.Instant;
import java.util.UUID;
public record IncidentTicketResponse(UUID ticketId, String title, TicketPriority priority, TicketStatus status,
        UUID serviceId, String serviceName, IncidentAssociationSource associationSource, Double similarityScore,
        Instant createdAt, Instant associatedAt) {}
