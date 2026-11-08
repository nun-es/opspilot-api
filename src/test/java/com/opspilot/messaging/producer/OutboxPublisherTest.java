package com.opspilot.messaging.producer;

import com.opspilot.messaging.config.OutboxDestination;
import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.model.OutboxEvent;
import com.opspilot.repository.OutboxEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class OutboxPublisherTest {

    private OutboxEventRepository repository;
    private TicketCreatedPublisher rabbitPublisher;
    private TicketCreatedPublisher sqsPublisher;
    private OutboxPublisher publisher;

    @BeforeEach
    void setUp() {
        repository = mock(OutboxEventRepository.class);
        rabbitPublisher = mock(TicketCreatedPublisher.class);
        sqsPublisher = mock(TicketCreatedPublisher.class);
        when(rabbitPublisher.destination()).thenReturn(OutboxDestination.RABBITMQ);
        when(sqsPublisher.destination()).thenReturn(OutboxDestination.SQS);
        publisher = new OutboxPublisher(
                repository,
                List.of(rabbitPublisher, sqsPublisher),
                100,
                Duration.ofSeconds(1),
                2.0,
                Duration.ofMinutes(1)
        );
    }

    @Test
    void marksEventPublishedOnlyAfterTransportConfirmation() {
        OutboxEvent event = event(OutboxDestination.RABBITMQ);
        pending(event);

        publisher.publishPendingEvents();

        verify(rabbitPublisher).publish(
                event.getId(),
                event.toTicketCreatedEvent()
        );
        verify(sqsPublisher, never()).publish(any(), any());
        assertNotNull(event.getPublishedAt());
        assertNull(event.getLastError());
        assertEquals(0, event.getAttempts());
    }

    @Test
    void preservesPendingEventAndAppliesExponentialRetryAfterFailure() {
        OutboxEvent event = event(OutboxDestination.SQS);
        pending(event);
        doThrow(new IllegalStateException("broker unavailable"))
                .when(sqsPublisher)
                .publish(event.getId(), event.toTicketCreatedEvent());

        publisher.publishPendingEvents();
        Instant firstRetryAt = event.getNextAttemptAt();
        publisher.publishPendingEvents();
        Instant secondRetryAt = event.getNextAttemptAt();

        assertNull(event.getPublishedAt());
        assertEquals(2, event.getAttempts());
        assertEquals(
                "IllegalStateException: broker unavailable",
                event.getLastError()
        );
        assertTrue(firstRetryAt.isAfter(event.getCreatedAt()));
        assertTrue(secondRetryAt.isAfter(firstRetryAt));
        verify(sqsPublisher, times(2)).publish(
                event.getId(),
                event.toTicketCreatedEvent()
        );
        verify(rabbitPublisher, never()).publish(any(), any());
    }

    @Test
    void routesEachPersistedDestinationToExactlyOneTransport() {
        OutboxEvent rabbitEvent = event(OutboxDestination.RABBITMQ);
        OutboxEvent sqsEvent = event(OutboxDestination.SQS);
        when(repository.lockPendingForPublication(any(Instant.class), eq(100)))
                .thenReturn(List.of(rabbitEvent, sqsEvent));

        publisher.publishPendingEvents();

        verify(rabbitPublisher).publish(
                rabbitEvent.getId(),
                rabbitEvent.toTicketCreatedEvent()
        );
        verify(rabbitPublisher, never()).publish(
                sqsEvent.getId(),
                sqsEvent.toTicketCreatedEvent()
        );
        verify(sqsPublisher).publish(
                sqsEvent.getId(),
                sqsEvent.toTicketCreatedEvent()
        );
        verify(sqsPublisher, never()).publish(
                rabbitEvent.getId(),
                rabbitEvent.toTicketCreatedEvent()
        );
        assertNotNull(rabbitEvent.getPublishedAt());
        assertNotNull(sqsEvent.getPublishedAt());
    }

    @Test
    void keepsEventPendingWhenItsPersistedTransportIsUnavailable() {
        OutboxPublisher rabbitOnlyPublisher = new OutboxPublisher(
                repository,
                List.of(rabbitPublisher),
                100,
                Duration.ofSeconds(1),
                2.0,
                Duration.ofMinutes(1)
        );
        OutboxEvent event = event(OutboxDestination.SQS);
        pending(event);

        rabbitOnlyPublisher.publishPendingEvents();

        assertNull(event.getPublishedAt());
        assertEquals(1, event.getAttempts());
        assertEquals(
                "IllegalStateException: No TicketCreated publisher configured for SQS",
                event.getLastError()
        );
        verify(rabbitPublisher, never()).publish(any(), any());
    }

    private OutboxEvent event(OutboxDestination destination) {
        OutboxEvent event = OutboxEvent.ticketCreated(
                new TicketCreatedEvent(UUID.randomUUID(), UUID.randomUUID()),
                destination
        );
        ReflectionTestUtils.invokeMethod(event, "prePersist");
        return event;
    }

    private void pending(OutboxEvent event) {
        when(repository.lockPendingForPublication(any(Instant.class), eq(100)))
                .thenReturn(List.of(event));
    }
}
