package com.opspilot.messaging.recovery;

import com.opspilot.exception.TicketAiAnalysisInProgressException;
import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.service.TicketAiAnalysisPersistenceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

@Component
public class TicketAiDeadLetterRecoverer implements MessageRecoverer {

    private static final Logger log = LoggerFactory.getLogger(
            TicketAiDeadLetterRecoverer.class
    );

    private final MessageConverter messageConverter;
    private final TicketAiAnalysisPersistenceService persistenceService;
    private final MessageRecoverer dlqRepublishRecoverer;

    public TicketAiDeadLetterRecoverer(
            MessageConverter messageConverter,
            TicketAiAnalysisPersistenceService persistenceService,
            @Qualifier("ticketAiDlqRepublishRecoverer")
            MessageRecoverer dlqRepublishRecoverer
    ) {
        this.messageConverter = messageConverter;
        this.persistenceService = persistenceService;
        this.dlqRepublishRecoverer = dlqRepublishRecoverer;
    }

    @Override
    public void recover(Message message, Throwable cause) {
        Object payload = messageConverter.fromMessage(message);
        if (!(payload instanceof TicketCreatedEvent event)) {
            throw new IllegalArgumentException(
                    "Unexpected payload in ticket AI analysis queue"
            );
        }

        if (!hasCause(cause, TicketAiAnalysisInProgressException.class)) {
            persistenceService.markFailed(event.ticketId(), event.tenantId());
        }
        log.error(
                "Ticket AI analysis exhausted retries; sending to DLQ. " +
                        "ticketId={}, tenantId={}, failure={}",
                event.ticketId(),
                event.tenantId(),
                cause.getClass().getSimpleName()
        );
        dlqRepublishRecoverer.recover(message, cause);
    }

    private boolean hasCause(Throwable failure, Class<? extends Throwable> type) {
        Throwable current = failure;
        while (current != null) {
            if (type.isInstance(current)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
