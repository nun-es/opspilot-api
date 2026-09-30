package com.opspilot.messaging.producer;

import com.opspilot.messaging.config.RabbitConfig;
import com.opspilot.messaging.event.UserInvitationEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class UserInvitationProducerTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    @InjectMocks
    private UserInvitationProducer producer;

    @Test
    void shouldPublishCompleteEventToInvitationRoute() {
        UserInvitationEvent event = event();

        producer.publish(event);

        verify(rabbitTemplate).convertAndSend(
                RabbitConfig.OPSPILOT_EXCHANGE,
                RabbitConfig.USER_INVITED_ROUTING_KEY,
                event
        );
    }

    @Test
    void shouldPropagateBrokerFailureToCallingTransaction() {
        UserInvitationEvent event = event();
        doThrow(new AmqpException("broker unavailable"))
                .when(rabbitTemplate)
                .convertAndSend(RabbitConfig.OPSPILOT_EXCHANGE, RabbitConfig.USER_INVITED_ROUTING_KEY, event);

        AmqpException exception = assertThrows(AmqpException.class, () -> producer.publish(event));

        assertEquals("broker unavailable", exception.getMessage());
    }

    private UserInvitationEvent event() {
        return new UserInvitationEvent(
                UUID.randomUUID(),
                "Invited User",
                "invited@opspilot.com",
                "invitation-token"
        );
    }
}
