package com.opspilot.messaging.producer;

import com.opspilot.messaging.config.RabbitConfig;
import com.opspilot.messaging.event.TicketCorrelationRequestedEvent;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

@Component
public class TicketCorrelationProducer {

    private final RabbitTemplate rabbitTemplate;

    public TicketCorrelationProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publish(TicketCorrelationRequestedEvent event) {
        rabbitTemplate.convertAndSend(
                RabbitConfig.OPSPILOT_EXCHANGE,
                RabbitConfig.TICKET_CORRELATION_ROUTING_KEY,
                event
        );
    }
}
