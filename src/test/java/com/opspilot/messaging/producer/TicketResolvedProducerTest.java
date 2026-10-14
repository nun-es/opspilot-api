package com.opspilot.messaging.producer;

import com.opspilot.messaging.config.RabbitConfig;
import com.opspilot.messaging.event.TicketResolvedEvent;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.util.UUID;

import static org.mockito.Mockito.*;

class TicketResolvedProducerTest {
    @Test void publishesToEmbeddingRoute() {
        RabbitTemplate rabbit = mock(RabbitTemplate.class);
        TicketResolvedEvent event = new TicketResolvedEvent(UUID.randomUUID(), UUID.randomUUID());
        new TicketResolvedProducer(rabbit).publish(event);
        verify(rabbit).convertAndSend(RabbitConfig.OPSPILOT_EXCHANGE,
                RabbitConfig.TICKET_RESOLVED_ROUTING_KEY, event);
    }
}
