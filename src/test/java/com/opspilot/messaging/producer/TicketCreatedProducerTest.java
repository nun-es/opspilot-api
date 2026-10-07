package com.opspilot.messaging.producer;

import com.opspilot.messaging.event.TicketCreatedEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.util.UUID;

import static com.opspilot.messaging.config.RabbitConfig.OPSPILOT_EXCHANGE;
import static com.opspilot.messaging.config.RabbitConfig.TICKET_CREATED_ROUTING_KEY;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class TicketCreatedProducerTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    @InjectMocks
    private TicketCreatedProducer producer;

    @Test
    void shouldPublishTicketAndTenantToCreatedTicketRoute() {
        UUID ticketId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();

        producer.publish(ticketId, tenantId);

        ArgumentCaptor<TicketCreatedEvent> captor = ArgumentCaptor.forClass(
                TicketCreatedEvent.class
        );
        verify(rabbitTemplate).convertAndSend(
                eq(OPSPILOT_EXCHANGE),
                eq(TICKET_CREATED_ROUTING_KEY),
                captor.capture()
        );
        assertEquals(ticketId, captor.getValue().ticketId());
        assertEquals(tenantId, captor.getValue().tenantId());
    }

    @Test
    void shouldPropagateBrokerFailure() {
        UUID ticketId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        doThrow(new AmqpException("broker unavailable"))
                .when(rabbitTemplate)
                .convertAndSend(
                        eq(OPSPILOT_EXCHANGE),
                        eq(TICKET_CREATED_ROUTING_KEY),
                        any(TicketCreatedEvent.class)
                );

        AmqpException exception = assertThrows(
                AmqpException.class,
                () -> producer.publish(ticketId, tenantId)
        );

        assertEquals("broker unavailable", exception.getMessage());
    }
}
