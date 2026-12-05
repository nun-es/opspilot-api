package com.opspilot.messaging.consumer;

import com.opspilot.messaging.config.RabbitConfig;
import com.opspilot.messaging.event.TicketCorrelationRequestedEvent;
import com.opspilot.service.IncidentCorrelationService;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class TicketCorrelationConsumer {

    private final IncidentCorrelationService incidentCorrelationService;

    public TicketCorrelationConsumer(IncidentCorrelationService incidentCorrelationService) {
        this.incidentCorrelationService = incidentCorrelationService;
    }

    @RabbitListener(
            queues = RabbitConfig.TICKET_CORRELATION_QUEUE,
            containerFactory = "ticketCorrelationListenerContainerFactory"
    )
    public void consume(TicketCorrelationRequestedEvent event) {
        incidentCorrelationService.process(event.tenantId(), event.ticketId());
    }
}
