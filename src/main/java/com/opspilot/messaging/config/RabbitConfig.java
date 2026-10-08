package com.opspilot.messaging.config;

import com.opspilot.exception.AiProviderPermanentException;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.messaging.recovery.TicketAiDeadLetterRecoverer;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.rabbit.retry.RepublishMessageRecoverer;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.amqp.autoconfigure.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;


@Configuration
public class RabbitConfig {

    public static final String USER_INVITATION_QUEUE = "user.invitation.email";

    public static final String TICKET_AI_ANALYSIS_QUEUE = "ticket.ai.analysis";

    public static final String TICKET_AI_ANALYSIS_DLQ = "ticket.ai.analysis.dlq";

    public static final String TICKET_AI_DEAD_LETTER_EXCHANGE =
            "ticket.ai.analysis.dlx";

    public static final String TICKET_AI_DEAD_LETTER_ROUTING_KEY =
            "ticket.ai.analysis.failed";

    public static final String OPSPILOT_EXCHANGE = "opspilot.events";

    public static final String USER_INVITED_ROUTING_KEY = "user.invited";

    public static final String TICKET_CREATED_ROUTING_KEY = "ticket.created";

    @Bean
    public Queue userInvitationQueue() {
        return new Queue(USER_INVITATION_QUEUE, true);
    }

    @Bean
    public Queue ticketAiAnalysisQueue() {
        // Keep this declaration argument-free for compatibility with an already
        // existing queue. Exhausted messages are safely republished to the DLX.
        return new Queue(TICKET_AI_ANALYSIS_QUEUE, true);
    }

    @Bean
    public Queue ticketAiAnalysisDlq() {
        return new Queue(TICKET_AI_ANALYSIS_DLQ, true);
    }

    @Bean
    public DirectExchange ticketAiDeadLetterExchange() {
        return new DirectExchange(TICKET_AI_DEAD_LETTER_EXCHANGE);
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
    public Binding ticketAiAnalysisBinding(
            @Qualifier("ticketAiAnalysisQueue") Queue ticketAiAnalysisQueue,
            DirectExchange opspilotExchange
    ) {
        return BindingBuilder
                .bind(ticketAiAnalysisQueue)
                .to(opspilotExchange)
                .with(TICKET_CREATED_ROUTING_KEY);
    }

    @Bean
    public Binding ticketAiAnalysisDeadLetterBinding(
            @Qualifier("ticketAiAnalysisDlq") Queue dlq,
            @Qualifier("ticketAiDeadLetterExchange") DirectExchange dlx
    ) {
        return BindingBuilder.bind(dlq)
                .to(dlx)
                .with(TICKET_AI_DEAD_LETTER_ROUTING_KEY);
    }

    @Bean
    public MessageConverter messageConverter() {
        return new JacksonJsonMessageConverter("com.opspilot.messaging.event");
    }

    @Bean("ticketAiDlqRepublishRecoverer")
    public MessageRecoverer ticketAiDlqRepublishRecoverer(
            RabbitTemplate rabbitTemplate
    ) {
        RepublishMessageRecoverer recoverer = new RepublishMessageRecoverer(
                rabbitTemplate,
                TICKET_AI_DEAD_LETTER_EXCHANGE,
                TICKET_AI_DEAD_LETTER_ROUTING_KEY
        );
        recoverer.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        recoverer.includeStackTrace(false);
        return recoverer;
    }

    @Bean("ticketAiRetryInterceptor")
    public MethodInterceptor ticketAiRetryInterceptor(
            TicketAiDeadLetterRecoverer recoverer
    ) {
        return RetryInterceptorBuilder.stateless()
                // maxRetries excludes the initial delivery: 1 + 2 = 3 attempts.
                .maxRetries(2)
                .backOffOptions(1_000, 2.0, 5_000)
                .configureRetryPolicy(policy -> policy.excludes(
                        AiProviderPermanentException.class,
                        TicketNotFoundException.class
                ))
                .recoverer(recoverer)
                .build();
    }

    @Bean("ticketAiListenerContainerFactory")
    public SimpleRabbitListenerContainerFactory ticketAiListenerContainerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer,
            ConnectionFactory connectionFactory,
            @Qualifier("ticketAiRetryInterceptor") MethodInterceptor retryInterceptor
    ) {
        SimpleRabbitListenerContainerFactory factory =
                new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connectionFactory);
        factory.setAdviceChain(retryInterceptor);
        return factory;
    }
}
