package com.opspilot.repository;

import com.opspilot.enums.IncidentAssociationSource;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketStatus;

import java.time.Instant;
import java.util.UUID;

public record IncidentTicketView(
        UUID incidentId,
        UUID ticketId,
        String title,
        TicketPriority priority,
        TicketStatus status,
        UUID serviceId,
        String serviceName,
        IncidentAssociationSource associationSource,
        Double similarityScore,
        Instant ticketCreatedAt,
        Instant associatedAt
) {}
