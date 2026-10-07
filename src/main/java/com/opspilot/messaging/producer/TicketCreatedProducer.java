package com.opspilot.messaging.producer;

import com.opspilot.messaging.event.TicketCreatedEvent;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

import static com.opspilot.messaging.config.RabbitConfig.OPSPILOT_EXCHANGE;
import static com.opspilot.messaging.config.RabbitConfig.TICKET_CREATED_ROUTING_KEY;

@Component
public class TicketCreatedProducer {

    private final RabbitTemplate rabbitTemplate;

    public TicketCreatedProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publish(
            UUID ticketId,
            UUID tenantId
    ) {
        TicketCreatedEvent event = new TicketCreatedEvent(
                ticketId,
                tenantId
        );

        rabbitTemplate.convertAndSend(
                OPSPILOT_EXCHANGE,
                TICKET_CREATED_ROUTING_KEY,
                event
        );
    }
}
