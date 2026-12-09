package com.opspilot.messaging.listener;

import com.opspilot.messaging.config.OutboxDestination;
import com.opspilot.messaging.config.TicketCreatedMessagingProperties;
import com.opspilot.messaging.event.TicketCorrelationRequestedEvent;
import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.messaging.event.TicketResolvedEvent;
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
class OutboxEventListenerTest {

    @Mock
    private OutboxEventRepository repository;

    @Mock
    private TicketCreatedMessagingProperties properties;

    @Test
    void shouldStoreCreatedTicketInOutboxBeforeCommit() {
        org.mockito.Mockito.when(properties.provider())
                .thenReturn(OutboxDestination.RABBITMQ);
        OutboxEventListener listener = new OutboxEventListener(repository, properties);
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
        OutboxEventListener listener = new OutboxEventListener(repository, properties);

        listener.handle(event());

        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(
                OutboxEvent.class
        );
        verify(repository).save(captor.capture());
        assertEquals(OutboxDestination.SQS, captor.getValue().getDestination());
    }

    @Test
    void shouldStoreResolvedTicketForRabbitMq() {
        OutboxEventListener listener = new OutboxEventListener(repository, properties);
        TicketResolvedEvent event = new TicketResolvedEvent(UUID.randomUUID(), UUID.randomUUID());

        listener.handle(event);

        OutboxEvent stored = saved();
        assertEquals(OutboxEvent.TICKET_RESOLVED, stored.getEventType());
        assertEquals(event.ticketId(), stored.getAggregateId());
        assertEquals(event.tenantId(), stored.getTenantId());
        assertEquals(OutboxDestination.RABBITMQ, stored.getDestination());
        assertEquals(event, stored.toMessage());
    }

    @Test
    void shouldStoreCorrelationRequestForRabbitMq() {
        OutboxEventListener listener = new OutboxEventListener(repository, properties);
        TicketCorrelationRequestedEvent event =
                new TicketCorrelationRequestedEvent(UUID.randomUUID(), UUID.randomUUID());

        listener.handle(event);

        OutboxEvent stored = saved();
        assertEquals(OutboxEvent.TICKET_CORRELATION_REQUESTED, stored.getEventType());
        assertEquals(event.ticketId(), stored.getAggregateId());
        assertEquals(event.tenantId(), stored.getTenantId());
        assertEquals(OutboxDestination.RABBITMQ, stored.getDestination());
        assertEquals(event, stored.toMessage());
    }

    private OutboxEvent saved() {
        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(repository).save(captor.capture());
        return captor.getValue();
    }

    private TicketCreatedEvent event() {
        return new TicketCreatedEvent(UUID.randomUUID(), UUID.randomUUID());
    }
}
