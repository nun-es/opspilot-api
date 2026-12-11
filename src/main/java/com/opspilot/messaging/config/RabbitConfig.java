package com.opspilot.messaging.config;

import com.opspilot.exception.AiProviderPermanentException;
import com.opspilot.exception.AiProviderTransientException;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.messaging.recovery.TicketAiDeadLetterRecoverer;
import com.opspilot.messaging.recovery.SlaAlertDeadLetterRecoverer;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory.ConfirmType;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.rabbit.retry.RepublishMessageRecoverer;
import org.springframework.amqp.rabbit.retry.RepublishMessageRecovererWithConfirms;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.amqp.autoconfigure.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailParseException;

import java.time.Duration;


@Configuration
public class RabbitConfig {

    public static final String SLA_ALERT_QUEUE =
            "sla.alert.notification";

    public static final String SLA_ALERT_ROUTING_KEY =
            "sla.alert.created";

    public static final String SLA_ALERT_DLQ =
            "sla.alert.notification.dlq";

    public static final String SLA_ALERT_DLX =
            "sla.alert.notification.dlx";

    public static final String SLA_ALERT_FAILED_KEY =
            "sla.alert.failed";

    public static final String USER_INVITATION_QUEUE = "user.invitation.email";

    public static final String USER_INVITATION_DLQ =
            "user.invitation.email.dlq";

    public static final String USER_INVITATION_DLX =
            "user.invitation.email.dlx";

    public static final String USER_INVITATION_FAILED_ROUTING_KEY =
            "user.invitation.failed";

    public static final String TICKET_AI_ANALYSIS_QUEUE = "ticket.ai.analysis";

    public static final String TICKET_EMBEDDING_QUEUE =
            "ticket.solution.embedding";

    public static final String TICKET_EMBEDDING_DLQ =
            "ticket.solution.embedding.dlq";

    public static final String TICKET_EMBEDDING_DLX =
            "ticket.solution.embedding.dlx";

    public static final String TICKET_EMBEDDING_FAILED_ROUTING_KEY =
            "ticket.solution.embedding.failed";

    public static final String TICKET_AI_ANALYSIS_DLQ = "ticket.ai.analysis.dlq";

    public static final String TICKET_AI_DEAD_LETTER_EXCHANGE =
            "ticket.ai.analysis.dlx";

    public static final String TICKET_AI_DEAD_LETTER_ROUTING_KEY =
            "ticket.ai.analysis.failed";

    public static final String OPSPILOT_EXCHANGE = "opspilot.events";

    public static final String USER_INVITED_ROUTING_KEY = "user.invited";

    public static final String TICKET_RESOLVED_ROUTING_KEY =
            "ticket.resolved";

    public static final String TICKET_CREATED_ROUTING_KEY = "ticket.created";

    public static final String TICKET_CORRELATION_QUEUE =
            "ticket.incident.correlation";

    public static final String TICKET_CORRELATION_ROUTING_KEY =
            "ticket.correlation.requested";

    public static final String TICKET_CORRELATION_DLQ =
            "ticket.incident.correlation.dlq";

    public static final String TICKET_CORRELATION_DLX =
            "ticket.incident.correlation.dlx";

    public static final String TICKET_CORRELATION_FAILED_ROUTING_KEY =
            "ticket.correlation.failed";

    @Bean
    public Queue userInvitationQueue() {
        // Keep the existing arguments: persistent brokers may already have this queue.
        return new Queue(USER_INVITATION_QUEUE, true);
    }

    @Bean
    public Queue userInvitationDlq() {
        return new Queue(USER_INVITATION_DLQ, true);
    }

    @Bean
    public DirectExchange userInvitationDeadLetterExchange() {
        return new DirectExchange(USER_INVITATION_DLX);
    }

    @Bean
    public Binding userInvitationDeadLetterBinding(
            @Qualifier("userInvitationDlq") Queue dlq,
            @Qualifier("userInvitationDeadLetterExchange") DirectExchange dlx
    ) {
        return BindingBuilder.bind(dlq).to(dlx)
                .with(USER_INVITATION_FAILED_ROUTING_KEY);
    }

    @Bean
    public Queue ticketAiAnalysisQueue() {
        return new Queue(TICKET_AI_ANALYSIS_QUEUE, true);
    }

    @Bean
    public Queue ticketCorrelationQueue() {
        return new Queue(TICKET_CORRELATION_QUEUE, true);
    }

    @Bean
    public Queue ticketCorrelationDlq() {
        return new Queue(TICKET_CORRELATION_DLQ, true);
    }

    @Bean
    public DirectExchange ticketCorrelationDeadLetterExchange() {
        return new DirectExchange(TICKET_CORRELATION_DLX);
    }

    @Bean
    public Binding ticketCorrelationDeadLetterBinding(
            @Qualifier("ticketCorrelationDlq") Queue queue,
            @Qualifier("ticketCorrelationDeadLetterExchange") DirectExchange exchange
    ) {
        return BindingBuilder.bind(queue)
                .to(exchange)
                .with(TICKET_CORRELATION_FAILED_ROUTING_KEY);
    }

    @Bean
    public Queue ticketEmbeddingQueue() {
        // Keep the existing arguments: persistent brokers may already have this queue.
        return new Queue(TICKET_EMBEDDING_QUEUE, true);
    }

    @Bean
    public Queue ticketEmbeddingDlq() {
        return new Queue(TICKET_EMBEDDING_DLQ, true);
    }

    @Bean
    public DirectExchange ticketEmbeddingDeadLetterExchange() {
        return new DirectExchange(TICKET_EMBEDDING_DLX);
    }

    @Bean
    public Queue slaAlertQueue() {
        return QueueBuilder.durable(SLA_ALERT_QUEUE)
                .deadLetterExchange(SLA_ALERT_DLX)
                .deadLetterRoutingKey(SLA_ALERT_FAILED_KEY)
                .build();
    }

    @Bean
    public Queue slaAlertDlq() {
        return QueueBuilder.durable(SLA_ALERT_DLQ).build();
    }

    @Bean
    public DirectExchange slaAlertDeadLetterExchange() {
        return new DirectExchange(SLA_ALERT_DLX);
    }

    @Bean
    public Binding slaAlertBinding(
            @Qualifier("slaAlertQueue") Queue queue,
            @Qualifier("opspilotExchange") DirectExchange exchange
    ) {
        return BindingBuilder.bind(queue)
                .to(exchange)
                .with(SLA_ALERT_ROUTING_KEY);
    }

    @Bean
    public Binding slaAlertDlqBinding(
            @Qualifier("slaAlertDlq") Queue queue,
            @Qualifier("slaAlertDeadLetterExchange")
            DirectExchange exchange
    ) {
        return BindingBuilder.bind(queue)
                .to(exchange)
                .with(SLA_ALERT_FAILED_KEY);
    }

    @Bean
    public Binding ticketEmbeddingDeadLetterBinding(
            @Qualifier("ticketEmbeddingDlq") Queue dlq,
            @Qualifier("ticketEmbeddingDeadLetterExchange") DirectExchange dlx
    ) {
        return BindingBuilder.bind(dlq).to(dlx)
                .with(TICKET_EMBEDDING_FAILED_ROUTING_KEY);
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
    public Binding ticketCorrelationBinding(
            @Qualifier("ticketCorrelationQueue") Queue queue,
            @Qualifier("opspilotExchange") DirectExchange exchange
    ) {
        return BindingBuilder.bind(queue)
                .to(exchange)
                .with(TICKET_CORRELATION_ROUTING_KEY);
    }

    @Bean
    public Binding ticketEmbeddingBinding(
            @Qualifier("ticketEmbeddingQueue") Queue queue,
            @Qualifier("opspilotExchange") DirectExchange exchange
    ) {
        return BindingBuilder
                .bind(queue)
                .to(exchange)
                .with(TICKET_RESOLVED_ROUTING_KEY);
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

    @Bean("ticketEmbeddingDlqRepublishRecoverer")
    public MessageRecoverer ticketEmbeddingDlqRepublishRecoverer(
            ConnectionFactory connectionFactory
    ) {
        return republishToDeadLetterWithConfirms(
                connectionFactory,
                TICKET_EMBEDDING_DLX,
                TICKET_EMBEDDING_FAILED_ROUTING_KEY
        );
    }

    @Bean("ticketCorrelationDlqRepublishRecoverer")
    public MessageRecoverer ticketCorrelationDlqRepublishRecoverer(
            ConnectionFactory connectionFactory
    ) {
        return republishToDeadLetterWithConfirms(
                connectionFactory,
                TICKET_CORRELATION_DLX,
                TICKET_CORRELATION_FAILED_ROUTING_KEY
        );
    }

    @Bean("slaAlertDlqRepublishRecoverer")
    public MessageRecoverer slaAlertDlqRepublishRecoverer(
            ConnectionFactory connectionFactory
    ) {
        return republishToDeadLetterWithConfirms(
                connectionFactory,
                SLA_ALERT_DLX,
                SLA_ALERT_FAILED_KEY
        );
    }

    @Bean("slaAlertRetryInterceptor")
    public MethodInterceptor slaAlertRetryInterceptor(
            SlaAlertDeadLetterRecoverer recoverer,
            @Value("${app.sla.retry.max-attempts:3}") int maxAttempts,
            @Value("${app.sla.retry.initial-interval:1s}") Duration initialInterval,
            @Value("${app.sla.retry.multiplier:2.0}") double multiplier,
            @Value("${app.sla.retry.max-interval:10s}") Duration maxInterval
    ) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("SLA alert max attempts must be positive");
        }
        return RetryInterceptorBuilder.stateless()
                .maxRetries(maxAttempts - 1)
                .backOffOptions(initialInterval.toMillis(), multiplier,
                        maxInterval.toMillis())
                .configureRetryPolicy(policy -> policy.excludes(
                        MailAuthenticationException.class,
                        MailParseException.class,
                        IllegalArgumentException.class
                ))
                .recoverer(recoverer)
                .build();
    }

    @Bean("slaAlertListenerContainerFactory")
    public SimpleRabbitListenerContainerFactory slaAlertListenerContainerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer,
            ConnectionFactory connectionFactory,
            @Qualifier("slaAlertRetryInterceptor") MethodInterceptor retryInterceptor
    ) {
        return requeueingListenerContainerFactory(
                configurer, connectionFactory, retryInterceptor);
    }

    @Bean("userInvitationDlqRepublishRecoverer")
    public MessageRecoverer userInvitationDlqRepublishRecoverer(
            ConnectionFactory connectionFactory
    ) {
        return republishToDeadLetterWithConfirms(
                connectionFactory,
                USER_INVITATION_DLX,
                USER_INVITATION_FAILED_ROUTING_KEY
        );
    }

    /**
     * Retries SMTP failures that can succeed later. Invalid credentials or an
     * invalid message go straight to the DLQ, as for SLA alert e-mails.
     */
    @Bean("userInvitationRetryInterceptor")
    public MethodInterceptor userInvitationRetryInterceptor(
            @Qualifier("userInvitationDlqRepublishRecoverer") MessageRecoverer recoverer,
            @Value("${app.invitation.retry.max-attempts:3}") int maxAttempts,
            @Value("${app.invitation.retry.initial-interval:1s}") Duration initialInterval,
            @Value("${app.invitation.retry.multiplier:2.0}") double multiplier,
            @Value("${app.invitation.retry.max-interval:10s}") Duration maxInterval
    ) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("User invitation max attempts must be positive");
        }
        return RetryInterceptorBuilder.stateless()
                // maxRetries excludes the initial delivery.
                .maxRetries(maxAttempts - 1)
                .backOffOptions(initialInterval.toMillis(), multiplier,
                        maxInterval.toMillis())
                .configureRetryPolicy(policy -> policy.excludes(
                        MailAuthenticationException.class,
                        MailParseException.class,
                        IllegalArgumentException.class
                ))
                .recoverer(recoverer)
                .build();
    }

    @Bean("userInvitationListenerContainerFactory")
    public SimpleRabbitListenerContainerFactory userInvitationListenerContainerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer,
            ConnectionFactory connectionFactory,
            @Qualifier("userInvitationRetryInterceptor") MethodInterceptor retryInterceptor
    ) {
        return requeueingListenerContainerFactory(
                configurer, connectionFactory, retryInterceptor);
    }

    @Bean("ticketEmbeddingRetryInterceptor")
    public MethodInterceptor ticketEmbeddingRetryInterceptor(
            @Qualifier("ticketEmbeddingDlqRepublishRecoverer") MessageRecoverer recoverer,
            @Value("${app.embedding.retry.max-attempts:3}") int maxAttempts,
            @Value("${app.embedding.retry.initial-interval:1s}") Duration initialInterval,
            @Value("${app.embedding.retry.multiplier:2.0}") double multiplier,
            @Value("${app.embedding.retry.max-interval:5s}") Duration maxInterval
    ) {
        return retryTransientFailures(
                "Embedding", recoverer, maxAttempts, initialInterval, multiplier, maxInterval);
    }

    @Bean("ticketEmbeddingListenerContainerFactory")
    public SimpleRabbitListenerContainerFactory ticketEmbeddingListenerContainerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer,
            ConnectionFactory connectionFactory,
            @Qualifier("ticketEmbeddingRetryInterceptor") MethodInterceptor retryInterceptor
    ) {
        return requeueingListenerContainerFactory(
                configurer, connectionFactory, retryInterceptor);
    }

    @Bean("ticketCorrelationRetryInterceptor")
    public MethodInterceptor ticketCorrelationRetryInterceptor(
            @Qualifier("ticketCorrelationDlqRepublishRecoverer") MessageRecoverer recoverer,
            @Value("${app.incidents.correlation.retry.max-attempts:3}") int maxAttempts,
            @Value("${app.incidents.correlation.retry.initial-interval:1s}") Duration initialInterval,
            @Value("${app.incidents.correlation.retry.multiplier:2.0}") double multiplier,
            @Value("${app.incidents.correlation.retry.max-interval:5s}") Duration maxInterval
    ) {
        return retryTransientFailures(
                "Incident correlation", recoverer, maxAttempts, initialInterval, multiplier, maxInterval);
    }

    @Bean("ticketCorrelationListenerContainerFactory")
    public SimpleRabbitListenerContainerFactory ticketCorrelationListenerContainerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer,
            ConnectionFactory connectionFactory,
            @Qualifier("ticketCorrelationRetryInterceptor") MethodInterceptor retryInterceptor
    ) {
        return requeueingListenerContainerFactory(
                configurer, connectionFactory, retryInterceptor);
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

    /**
     * Republishes a message that exhausted its retries to a dead letter
     * exchange, waiting for the broker to confirm the publication.
     */
    private MessageRecoverer republishToDeadLetterWithConfirms(
            ConnectionFactory connectionFactory,
            String deadLetterExchange,
            String routingKey
    ) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMandatory(true);
        RepublishMessageRecovererWithConfirms recoverer =
                new RepublishMessageRecovererWithConfirms(
                        template,
                        deadLetterExchange,
                        routingKey,
                        ConfirmType.CORRELATED
                );
        recoverer.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        recoverer.includeStackTrace(false);
        return recoverer;
    }

    /**
     * Retries only failures that can succeed later (AI provider and database
     * outages). Any other failure goes straight to the recoverer.
     */
    private MethodInterceptor retryTransientFailures(
            String flowName,
            MessageRecoverer recoverer,
            int maxAttempts,
            Duration initialInterval,
            double multiplier,
            Duration maxInterval
    ) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException(flowName + " max attempts must be positive");
        }
        return RetryInterceptorBuilder.stateless()
                // maxRetries excludes the initial delivery.
                .maxRetries(maxAttempts - 1)
                .backOffOptions(
                        initialInterval.toMillis(),
                        multiplier,
                        maxInterval.toMillis()
                )
                .configureRetryPolicy(policy -> policy.includes(
                        AiProviderTransientException.class,
                        TransientDataAccessException.class,
                        RecoverableDataAccessException.class,
                        DataAccessResourceFailureException.class
                ))
                .recoverer(recoverer)
                .build();
    }

    /**
     * A failed DLQ publish must not acknowledge and discard the source message,
     * so rejected messages are requeued.
     */
    private SimpleRabbitListenerContainerFactory requeueingListenerContainerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer,
            ConnectionFactory connectionFactory,
            MethodInterceptor retryInterceptor
    ) {
        SimpleRabbitListenerContainerFactory factory =
                new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connectionFactory);
        factory.setAdviceChain(retryInterceptor);
        factory.setDefaultRequeueRejected(true);
        return factory;
    }
}
