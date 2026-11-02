package com.opspilot.security.ticket;

import java.util.UUID;

public record TicketAccess(UUID userId, TicketAccessScope scope) {
}
