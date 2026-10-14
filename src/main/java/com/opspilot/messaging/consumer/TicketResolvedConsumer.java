package com.opspilot.messaging.consumer;

import com.opspilot.messaging.config.RabbitConfig;
import com.opspilot.messaging.event.TicketResolvedEvent;
import com.opspilot.service.TicketSolutionEmbeddingService;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class TicketResolvedConsumer {

    private final TicketSolutionEmbeddingService ticketSolutionEmbeddingService;

    public TicketResolvedConsumer(TicketSolutionEmbeddingService ticketSolutionEmbeddingService) {
        this.ticketSolutionEmbeddingService = ticketSolutionEmbeddingService;
    }

    @RabbitListener(
            queues = RabbitConfig.TICKET_EMBEDDING_QUEUE,
            containerFactory = "ticketEmbeddingListenerContainerFactory"
    )
    public void consume(TicketResolvedEvent event) {
        ticketSolutionEmbeddingService.indexTicket(event.tenantId(), event.ticketId());
    }
}
