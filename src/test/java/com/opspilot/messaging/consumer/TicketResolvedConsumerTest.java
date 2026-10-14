package com.opspilot.messaging.consumer;

import com.opspilot.messaging.event.TicketResolvedEvent;
import com.opspilot.service.TicketSolutionEmbeddingService;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.mockito.Mockito.*;

class TicketResolvedConsumerTest {
    @Test void indexesTicketWithinEventTenant() {
        TicketSolutionEmbeddingService service = mock(TicketSolutionEmbeddingService.class);
        TicketResolvedEvent event = new TicketResolvedEvent(UUID.randomUUID(), UUID.randomUUID());
        new TicketResolvedConsumer(service).consume(event);
        verify(service).indexTicket(event.tenantId(), event.ticketId());
    }
}
