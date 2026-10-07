package com.opspilot.messaging.consumer;

import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.service.TicketAiService;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import static com.opspilot.messaging.config.RabbitConfig.TICKET_AI_ANALYSIS_QUEUE;

@Component
public class TicketCreatedConsumer {

    private final TicketAiService ticketAiService;

    public TicketCreatedConsumer(TicketAiService ticketAiService) {
        this.ticketAiService = ticketAiService;
    }

    @RabbitListener(queues = TICKET_AI_ANALYSIS_QUEUE)
    public void consume(TicketCreatedEvent event) {
        ticketAiService.analyze(event.ticketId(), event.tenantId());
    }
}
