package com.opspilot.messaging.event;

import java.util.UUID;

public record TicketResolvedEvent(
        UUID tenantId,
        UUID ticketId
) {
}
