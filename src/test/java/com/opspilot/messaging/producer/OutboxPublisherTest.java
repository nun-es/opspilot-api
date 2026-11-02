package com.opspilot.messaging.producer;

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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OutboxPublisherTest {

    private final OutboxEventRepository repository =
            mock(OutboxEventRepository.class);
    private final TicketCreatedProducer producer =
            mock(TicketCreatedProducer.class);
    private final OutboxPublisher publisher = new OutboxPublisher(
            repository,
            producer,
            100,
            Duration.ofSeconds(1),
            2.0,
            Duration.ofMinutes(1)
    );
    private OutboxEvent event;

    @BeforeEach
    void setUp() {
        event = OutboxEvent.ticketCreated(new TicketCreatedEvent(
                UUID.randomUUID(),
                UUID.randomUUID()
        ));
        ReflectionTestUtils.invokeMethod(event, "prePersist");
        when(repository.lockPendingForPublication(any(Instant.class), eq(100)))
                .thenReturn(List.of(event));
    }

    @Test
    void marksEventPublishedOnlyAfterConfirmedPublication() {
        publisher.publishPendingEvents();

        verify(producer).publish(event.getId(), event.toTicketCreatedEvent());
        assertNotNull(event.getPublishedAt());
        assertNull(event.getLastError());
        assertEquals(0, event.getAttempts());
    }

    @Test
    void schedulesExponentialRetryWithoutLosingEvent() {
        doThrow(new IllegalStateException("broker unavailable"))
                .when(producer)
                .publish(event.getId(), event.toTicketCreatedEvent());
        Instant previousAttempt = event.getNextAttemptAt();

        publisher.publishPendingEvents();

        assertNull(event.getPublishedAt());
        assertEquals(1, event.getAttempts());
        assertEquals("IllegalStateException: broker unavailable", event.getLastError());
        assertNotNull(event.getNextAttemptAt());
        org.junit.jupiter.api.Assertions.assertTrue(
                event.getNextAttemptAt().isAfter(previousAttempt)
        );
    }
}
