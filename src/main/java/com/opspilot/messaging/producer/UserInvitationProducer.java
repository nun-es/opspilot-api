package com.opspilot.messaging.producer;

import com.opspilot.messaging.config.RabbitConfig;
import com.opspilot.messaging.event.UserInvitationEvent;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

@Component
public class UserInvitationProducer {
    private final RabbitTemplate rabbitTemplate;


    public UserInvitationProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publish(UserInvitationEvent event) {
        System.out.println("PUBLICANDO: " + event.email());
        rabbitTemplate.convertAndSend(RabbitConfig.OPSPILOT_EXCHANGE, RabbitConfig.USER_INVITED_ROUTING_KEY, event);
        System.out.println("PUBLICADO: " + event.email());
    }
}
