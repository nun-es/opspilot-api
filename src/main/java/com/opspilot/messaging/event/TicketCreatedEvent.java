package com.opspilot.messaging.event;

import java.util.UUID;

public record TicketCreatedEvent(
        UUID ticketId,
        UUID tenantId
) {
}
