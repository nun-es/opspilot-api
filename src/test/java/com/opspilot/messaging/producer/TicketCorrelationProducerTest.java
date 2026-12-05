package com.opspilot.messaging.producer;

import com.opspilot.messaging.config.RabbitConfig;
import com.opspilot.messaging.event.TicketCorrelationRequestedEvent;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class TicketCorrelationProducerTest {

    @Test
    void publishesToTheCorrelationRoute() {
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        TicketCorrelationRequestedEvent event =
                new TicketCorrelationRequestedEvent(UUID.randomUUID(), UUID.randomUUID());

        new TicketCorrelationProducer(rabbitTemplate).publish(event);

        verify(rabbitTemplate).convertAndSend(
                RabbitConfig.OPSPILOT_EXCHANGE,
                RabbitConfig.TICKET_CORRELATION_ROUTING_KEY,
                event
        );
    }
}
