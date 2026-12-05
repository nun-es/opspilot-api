package com.opspilot.messaging.event;

import java.util.UUID;

public record TicketCorrelationRequestedEvent(UUID ticketId, UUID tenantId) {
}
