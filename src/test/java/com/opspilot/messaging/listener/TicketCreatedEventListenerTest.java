package com.opspilot.messaging.listener;

import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.messaging.producer.TicketCreatedProducer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class TicketCreatedEventListenerTest {

    @Mock
    private TicketCreatedProducer producer;

    @InjectMocks
    private TicketCreatedEventListener listener;

    @Test
    void shouldPublishCreatedTicketAfterReceivingDomainEvent() {
        TicketCreatedEvent event = event();

        listener.handle(event);

        verify(producer).publish(event.ticketId(), event.tenantId());
    }

    @Test
    void shouldPropagatePublishingFailure() {
        TicketCreatedEvent event = event();
        doThrow(new IllegalStateException("broker unavailable"))
                .when(producer).publish(event.ticketId(), event.tenantId());

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> listener.handle(event)
        );

        assertEquals("broker unavailable", exception.getMessage());
    }

    private TicketCreatedEvent event() {
        return new TicketCreatedEvent(UUID.randomUUID(), UUID.randomUUID());
    }
}
