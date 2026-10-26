package com.opspilot.messaging.recovery;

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

        persistenceService.markFailed(event.ticketId(), event.tenantId(), cause);
        log.error(
                "Ticket AI analysis exhausted retries; sending to DLQ. " +
                        "ticketId={}, tenantId={}",
                event.ticketId(),
                event.tenantId(),
                cause
        );
        dlqRepublishRecoverer.recover(message, cause);
    }
}
