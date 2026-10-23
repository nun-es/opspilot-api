package com.opspilot.messaging.producer;
import com.opspilot.messaging.event.TicketCorrelationRequestedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import static com.opspilot.messaging.config.RabbitConfig.*;
@Component @RequiredArgsConstructor
public class TicketCorrelationProducer {
    private final RabbitTemplate rabbitTemplate;
    public void publish(TicketCorrelationRequestedEvent event){rabbitTemplate.convertAndSend(OPSPILOT_EXCHANGE,TICKET_CORRELATION_ROUTING_KEY,event);}
}
