package com.opspilot.messaging.recovery;

import com.opspilot.exception.TicketAiAnalysisInProgressException;
import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.service.TicketAiAnalysisPersistenceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.support.converter.MessageConverter;

import java.util.UUID;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TicketAiDeadLetterRecovererTest {

    @Mock
    private MessageConverter messageConverter;
    @Mock
    private TicketAiAnalysisPersistenceService persistenceService;
    @Mock
    private MessageRecoverer republishRecoverer;

    @Test
    void shouldPersistFailureBeforeRepublishingOriginalMessage() {
        TicketCreatedEvent event = new TicketCreatedEvent(
                UUID.randomUUID(),
                UUID.randomUUID()
        );
        Message originalMessage = new Message("original".getBytes());
        RuntimeException cause = new RuntimeException("Ollama unavailable");
        when(messageConverter.fromMessage(originalMessage)).thenReturn(event);
        TicketAiDeadLetterRecoverer recoverer = new TicketAiDeadLetterRecoverer(
                messageConverter,
                persistenceService,
                republishRecoverer
        );

        recoverer.recover(originalMessage, cause);

        var ordered = inOrder(persistenceService, republishRecoverer);
        ordered.verify(persistenceService).markFailed(
                event.ticketId(),
                event.tenantId()
        );
        ordered.verify(republishRecoverer).recover(originalMessage, cause);
    }

    @Test
    void shouldNotFailAnalysisClaimedByConcurrentOriginalDelivery() {
        TicketCreatedEvent event = new TicketCreatedEvent(
                UUID.randomUUID(),
                UUID.randomUUID()
        );
        Message originalMessage = new Message("original".getBytes());
        TicketAiAnalysisInProgressException cause =
                new TicketAiAnalysisInProgressException();
        when(messageConverter.fromMessage(originalMessage)).thenReturn(event);
        TicketAiDeadLetterRecoverer recoverer = new TicketAiDeadLetterRecoverer(
                messageConverter,
                persistenceService,
                republishRecoverer
        );

        recoverer.recover(originalMessage, cause);

        verify(persistenceService, never()).markFailed(
                event.ticketId(),
                event.tenantId()
        );
        verify(republishRecoverer).recover(originalMessage, cause);
    }
}
