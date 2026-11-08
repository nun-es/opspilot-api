package com.opspilot.messaging.listener;

import com.opspilot.messaging.config.OutboxDestination;
import com.opspilot.messaging.config.TicketCreatedMessagingProperties;
import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.model.OutboxEvent;
import com.opspilot.repository.OutboxEventRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class TicketCreatedEventListenerTest {

    @Mock
    private OutboxEventRepository repository;

    @Mock
    private TicketCreatedMessagingProperties properties;

    @Test
    void shouldStoreCreatedTicketInOutboxBeforeCommit() {
        org.mockito.Mockito.when(properties.provider())
                .thenReturn(OutboxDestination.RABBITMQ);
        TicketCreatedEventListener listener = new TicketCreatedEventListener(
                repository,
                properties
        );
        TicketCreatedEvent event = event();

        listener.handle(event);

        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(
                OutboxEvent.class
        );
        verify(repository).save(captor.capture());
        OutboxEvent stored = captor.getValue();
        assertEquals(OutboxEvent.TICKET_CREATED, stored.getEventType());
        assertEquals(event.ticketId(), stored.getAggregateId());
        assertEquals(event.tenantId(), stored.getTenantId());
        assertEquals(OutboxDestination.RABBITMQ, stored.getDestination());
        assertEquals(event, stored.toTicketCreatedEvent());
    }

    @Test
    void shouldPersistSqsAsDestinationWhenExplicitlySelected() {
        org.mockito.Mockito.when(properties.provider())
                .thenReturn(OutboxDestination.SQS);
        TicketCreatedEventListener listener = new TicketCreatedEventListener(
                repository,
                properties
        );

        listener.handle(event());

        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(
                OutboxEvent.class
        );
        verify(repository).save(captor.capture());
        assertEquals(OutboxDestination.SQS, captor.getValue().getDestination());
    }

    private TicketCreatedEvent event() {
        return new TicketCreatedEvent(UUID.randomUUID(), UUID.randomUUID());
    }
}
