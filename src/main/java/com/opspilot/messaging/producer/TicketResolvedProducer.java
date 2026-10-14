package com.opspilot.messaging.producer;

import com.opspilot.messaging.config.RabbitConfig;
import com.opspilot.messaging.event.TicketResolvedEvent;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

@Component
public class TicketResolvedProducer {

    private final RabbitTemplate rabbitTemplate;


    public TicketResolvedProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publish(TicketResolvedEvent event) {
        rabbitTemplate.convertAndSend(RabbitConfig.OPSPILOT_EXCHANGE, RabbitConfig.TICKET_RESOLVED_ROUTING_KEY, event);
    }
}
