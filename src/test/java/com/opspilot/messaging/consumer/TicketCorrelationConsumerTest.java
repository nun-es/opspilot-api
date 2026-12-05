package com.opspilot.messaging.consumer;

import com.opspilot.messaging.event.TicketCorrelationRequestedEvent;
import com.opspilot.service.IncidentCorrelationService;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class TicketCorrelationConsumerTest {

    private final IncidentCorrelationService service = mock(IncidentCorrelationService.class);
    private final TicketCorrelationConsumer consumer = new TicketCorrelationConsumer(service);
    private final TicketCorrelationRequestedEvent event =
            new TicketCorrelationRequestedEvent(UUID.randomUUID(), UUID.randomUUID());

    @Test
    void delegatesToCorrelationServiceWithTenantAndTicket() {
        consumer.consume(event);

        verify(service).process(event.tenantId(), event.ticketId());
    }

    @Test
    void propagatesFailuresSoTheConfiguredRetryCanHandleThem() {
        IllegalStateException failure = new IllegalStateException("offline");
        doThrow(failure).when(service).process(event.tenantId(), event.ticketId());

        IllegalStateException thrown = assertThrows(
                IllegalStateException.class,
                () -> consumer.consume(event)
        );

        assertSame(failure, thrown);
    }
}
