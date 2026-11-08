package com.opspilot.messaging.consumer;

import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.service.TicketAiService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import static com.opspilot.messaging.config.RabbitConfig.TICKET_AI_ANALYSIS_QUEUE;

@Component
public class TicketCreatedConsumer {

    static final String RETRY_ATTEMPT_HEADER = "x-opspilot-retry-attempt";

    private static final Logger log = LoggerFactory.getLogger(
            TicketCreatedConsumer.class
    );

    private final TicketAiService ticketAiService;

    public TicketCreatedConsumer(TicketAiService ticketAiService) {
        this.ticketAiService = ticketAiService;
    }

    @RabbitListener(
            queues = TICKET_AI_ANALYSIS_QUEUE,
            containerFactory = "ticketAiListenerContainerFactory"
    )
    public void consume(TicketCreatedEvent event, Message message) {
        Integer previousAttempt = message.getMessageProperties()
                .getHeader(RETRY_ATTEMPT_HEADER);
        int attempt = previousAttempt == null ? 1 : previousAttempt + 1;
        message.getMessageProperties().setHeader(RETRY_ATTEMPT_HEADER, attempt);

        log.info(
                "Processing ticket AI analysis attempt {}/3. ticketId={}, tenantId={}",
                attempt,
                event.ticketId(),
                event.tenantId()
        );
        try {
            ticketAiService.analyze(event.ticketId(), event.tenantId());
        } catch (RuntimeException exception) {
            log.warn(
                    "Ticket AI analysis attempt {}/3 failed. ticketId={}, tenantId={}, "
                            + "failure={}",
                    attempt,
                    event.ticketId(),
                    event.tenantId(),
                    exception.getClass().getSimpleName()
            );
            throw exception;
        }
    }
}
