package com.opspilot.messaging.consumer;

import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.service.TicketAiService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;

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
        Message message = new Message(new byte[0]);

        consumer.consume(event, message);

        verify(ticketAiService).analyze(event.ticketId(), event.tenantId());
        assertEquals(
                Integer.valueOf(1),
                message.getMessageProperties().getHeader(
                        TicketCreatedConsumer.RETRY_ATTEMPT_HEADER
                )
        );
    }

    @Test
    void shouldPropagateAnalysisFailureForRabbitListenerErrorHandling() {
        TicketCreatedEvent event = event();
        Message message = new Message(new byte[0]);
        doThrow(new IllegalStateException("analysis unavailable"))
                .when(ticketAiService).analyze(event.ticketId(), event.tenantId());

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> consumer.consume(event, message)
        );

        assertEquals("analysis unavailable", exception.getMessage());
    }

    @Test
    void shouldIncrementAttemptHeaderWhenRetryInterceptorCallsAgain() {
        TicketCreatedEvent event = event();
        Message message = new Message(new byte[0]);

        consumer.consume(event, message);
        consumer.consume(event, message);

        assertEquals(
                Integer.valueOf(2),
                message.getMessageProperties().getHeader(
                        TicketCreatedConsumer.RETRY_ATTEMPT_HEADER
                )
        );
    }

    private TicketCreatedEvent event() {
        return new TicketCreatedEvent(UUID.randomUUID(), UUID.randomUUID());
    }
}
