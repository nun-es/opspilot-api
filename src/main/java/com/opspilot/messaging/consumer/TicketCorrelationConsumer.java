package com.opspilot.messaging.consumer;
import com.opspilot.messaging.event.TicketCorrelationRequestedEvent;
import com.opspilot.service.IncidentCorrelationService;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import static com.opspilot.messaging.config.RabbitConfig.TICKET_CORRELATION_QUEUE;
@Component @RequiredArgsConstructor
public class TicketCorrelationConsumer {
    private final IncidentCorrelationService service;
    @RabbitListener(queues=TICKET_CORRELATION_QUEUE, containerFactory="ticketCorrelationListenerContainerFactory")
    public void consume(TicketCorrelationRequestedEvent event){service.process(event.tenantId(),event.ticketId());}
}
