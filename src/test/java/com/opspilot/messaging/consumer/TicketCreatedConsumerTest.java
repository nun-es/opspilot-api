package com.opspilot.messaging.consumer;

import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.service.TicketAiService;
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
class TicketCreatedConsumerTest {

    @Mock
    private TicketAiService ticketAiService;

    @InjectMocks
    private TicketCreatedConsumer consumer;

    @Test
    void shouldAnalyzeTicketFromConsumedEvent() {
        TicketCreatedEvent event = event();

        consumer.consume(event);

        verify(ticketAiService).analyze(event.ticketId(), event.tenantId());
    }

    @Test
    void shouldPropagateAnalysisFailureForRabbitListenerErrorHandling() {
        TicketCreatedEvent event = event();
        doThrow(new IllegalStateException("analysis unavailable"))
                .when(ticketAiService).analyze(event.ticketId(), event.tenantId());

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> consumer.consume(event)
        );

        assertEquals("analysis unavailable", exception.getMessage());
    }

    private TicketCreatedEvent event() {
        return new TicketCreatedEvent(UUID.randomUUID(), UUID.randomUUID());
    }
}
