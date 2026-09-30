package com.opspilot.messaging.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;


@Configuration
public class RabbitConfig {

    public static final String USER_INVITATION_QUEUE = "user.invitation.email";

    public static final String OPSPILOT_EXCHANGE = "opspilot.events";

    public static final String USER_INVITED_ROUTING_KEY = "user.invited";

    @Bean
    public Queue userInvitationQueue() {
        return new Queue(USER_INVITATION_QUEUE, true);
    }

    @Bean
    public DirectExchange opspilotExchange() {
        return new DirectExchange(OPSPILOT_EXCHANGE);
    }

    @Bean
    public Binding userInvitationBinding(
            Queue userInvitationQueue,
            DirectExchange opspilotExchange
    ) {
        return BindingBuilder
                .bind(userInvitationQueue)
                .to(opspilotExchange)
                .with(USER_INVITED_ROUTING_KEY);
    }

    @Bean
    public MessageConverter messageConverter() {
        return new JacksonJsonMessageConverter("com.opspilot.messaging.event");
    }
}
