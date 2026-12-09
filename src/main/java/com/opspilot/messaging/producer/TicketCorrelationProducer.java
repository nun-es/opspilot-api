package com.opspilot.messaging.producer;

import com.opspilot.messaging.config.RabbitConfig;
import com.opspilot.messaging.event.TicketCorrelationRequestedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TicketCorrelationProducer {

    private final RabbitTemplate rabbitTemplate;

    public void publish(TicketCorrelationRequestedEvent event) {
        rabbitTemplate.convertAndSend(
                RabbitConfig.OPSPILOT_EXCHANGE,
                RabbitConfig.TICKET_CORRELATION_ROUTING_KEY,
                event
        );
    }
}
