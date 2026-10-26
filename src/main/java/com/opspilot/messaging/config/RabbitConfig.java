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
    public static final String TICKET_CORRELATION_QUEUE = "ticket.incident.correlation";
    public static final String TICKET_CORRELATION_ROUTING_KEY = "ticket.correlation.requested";
    public static final String TICKET_CORRELATION_DLQ = "ticket.incident.correlation.dlq";
    public static final String TICKET_CORRELATION_DLX = "ticket.incident.correlation.dlx";
    public static final String TICKET_CORRELATION_FAILED_ROUTING_KEY = "ticket.correlation.failed";
    public static final String NOTIFICATION_QUEUE = "notification.dispatch";
    public static final String NOTIFICATION_ROUTING_KEY = "notification.requested";
    public static final String NOTIFICATION_DLQ = "notification.dispatch.dlq";
    public static final String NOTIFICATION_DLX = "notification.dispatch.dlx";
    public static final String NOTIFICATION_FAILED_KEY = "notification.failed";

    @Bean public Queue notificationQueue(){return QueueBuilder.durable(NOTIFICATION_QUEUE).deadLetterExchange(NOTIFICATION_DLX).deadLetterRoutingKey(NOTIFICATION_FAILED_KEY).build();}
    @Bean public Queue notificationDlq(){return QueueBuilder.durable(NOTIFICATION_DLQ).build();}
    @Bean public DirectExchange notificationDlx(){return new DirectExchange(NOTIFICATION_DLX);}
    @Bean public Binding notificationBinding(@Qualifier("notificationQueue")Queue q,@Qualifier("opspilotExchange")DirectExchange e){return BindingBuilder.bind(q).to(e).with(NOTIFICATION_ROUTING_KEY);}
    @Bean public Binding notificationDlqBinding(@Qualifier("notificationDlq")Queue q,@Qualifier("notificationDlx")DirectExchange e){return BindingBuilder.bind(q).to(e).with(NOTIFICATION_FAILED_KEY);}

    @Bean
    public Queue userInvitationQueue() {
        return new Queue(USER_INVITATION_QUEUE, true);
    }

    @Bean
    public Queue ticketAiAnalysisQueue() {
        return new Queue(TICKET_AI_ANALYSIS_QUEUE, true);
    }

    @Bean
    public Queue ticketCorrelationQueue() {
        return new Queue(TICKET_CORRELATION_QUEUE, true);
    }

    @Bean public Queue ticketCorrelationDlq() { return new Queue(TICKET_CORRELATION_DLQ, true); }
    @Bean public DirectExchange ticketCorrelationDeadLetterExchange() { return new DirectExchange(TICKET_CORRELATION_DLX); }
    @Bean public Binding ticketCorrelationDeadLetterBinding(
            @Qualifier("ticketCorrelationDlq") Queue queue,
            @Qualifier("ticketCorrelationDeadLetterExchange") DirectExchange exchange) {
        return BindingBuilder.bind(queue).to(exchange).with(TICKET_CORRELATION_FAILED_ROUTING_KEY);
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
        return BindingBuilder.bind(queue).to(exchange).with(TICKET_CORRELATION_ROUTING_KEY);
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

    @Bean("notificationDlqRecoverer") public MessageRecoverer notificationDlqRecoverer(RabbitTemplate template){RepublishMessageRecoverer r=new RepublishMessageRecoverer(template,NOTIFICATION_DLX,NOTIFICATION_FAILED_KEY);r.setDeliveryMode(MessageDeliveryMode.PERSISTENT);r.includeStackTrace(false);return r;}

    @Bean("notificationRetryInterceptor") public MethodInterceptor notificationRetryInterceptor(@Qualifier("notificationDlqRecoverer")MessageRecoverer recoverer,@Value("${app.notifications.retry.max-attempts:4}")int attempts){return RetryInterceptorBuilder.stateless().maxRetries(Math.max(0,attempts-1)).backOffOptions(1000,2,15000).recoverer(recoverer).build();}
    @Bean("notificationListenerContainerFactory") public SimpleRabbitListenerContainerFactory notificationListenerContainerFactory(SimpleRabbitListenerContainerFactoryConfigurer configurer,ConnectionFactory connectionFactory,@Qualifier("notificationRetryInterceptor")MethodInterceptor interceptor){SimpleRabbitListenerContainerFactory f=new SimpleRabbitListenerContainerFactory();configurer.configure(f,connectionFactory);f.setAdviceChain(interceptor);f.setDefaultRequeueRejected(true);return f;}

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
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMandatory(true);
        RepublishMessageRecovererWithConfirms recoverer =
                new RepublishMessageRecovererWithConfirms(
                        template, TICKET_EMBEDDING_DLX,
                        TICKET_EMBEDDING_FAILED_ROUTING_KEY, ConfirmType.CORRELATED);
        recoverer.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        recoverer.includeStackTrace(false);
        return recoverer;
    }

    @Bean("ticketCorrelationDlqRepublishRecoverer")
    public MessageRecoverer ticketCorrelationDlqRepublishRecoverer(ConnectionFactory connectionFactory) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMandatory(true);
        RepublishMessageRecovererWithConfirms recoverer = new RepublishMessageRecovererWithConfirms(
                template, TICKET_CORRELATION_DLX, TICKET_CORRELATION_FAILED_ROUTING_KEY, ConfirmType.CORRELATED);
        recoverer.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        recoverer.includeStackTrace(false);
        return recoverer;
    }

    @Bean("slaAlertDlqRepublishRecoverer")
    public MessageRecoverer slaAlertDlqRepublishRecoverer(
            ConnectionFactory connectionFactory
    ) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMandatory(true);
        RepublishMessageRecovererWithConfirms recoverer =
                new RepublishMessageRecovererWithConfirms(
                        template, SLA_ALERT_DLX, SLA_ALERT_FAILED_KEY,
                        ConfirmType.CORRELATED);
        recoverer.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        recoverer.includeStackTrace(false);
        return recoverer;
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
        SimpleRabbitListenerContainerFactory factory =
                new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connectionFactory);
        factory.setAdviceChain(retryInterceptor);
        factory.setDefaultRequeueRejected(true);
        return factory;
    }

    @Bean("ticketEmbeddingRetryInterceptor")
    public MethodInterceptor ticketEmbeddingRetryInterceptor(
            @Qualifier("ticketEmbeddingDlqRepublishRecoverer") MessageRecoverer recoverer,
            @Value("${app.embedding.retry.max-attempts:3}") int maxAttempts,
            @Value("${app.embedding.retry.initial-interval:1s}") Duration initialInterval,
            @Value("${app.embedding.retry.multiplier:2.0}") double multiplier,
            @Value("${app.embedding.retry.max-interval:5s}") Duration maxInterval
    ) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("Embedding max attempts must be positive");
        }
        return RetryInterceptorBuilder.stateless()
                .maxRetries(maxAttempts - 1)
                .backOffOptions(initialInterval.toMillis(), multiplier,
                        maxInterval.toMillis())
                .configureRetryPolicy(policy -> policy.includes(
                        AiProviderTransientException.class,
                        TransientDataAccessException.class,
                        RecoverableDataAccessException.class,
                        DataAccessResourceFailureException.class
                ))
                .recoverer(recoverer)
                .build();
    }

    @Bean("ticketEmbeddingListenerContainerFactory")
    public SimpleRabbitListenerContainerFactory ticketEmbeddingListenerContainerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer,
            ConnectionFactory connectionFactory,
            @Qualifier("ticketEmbeddingRetryInterceptor") MethodInterceptor retryInterceptor
    ) {
        SimpleRabbitListenerContainerFactory factory =
                new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connectionFactory);
        factory.setAdviceChain(retryInterceptor);
        // A failed DLQ publish must not acknowledge and discard the source message.
        factory.setDefaultRequeueRejected(true);
        return factory;
    }

    @Bean("ticketCorrelationRetryInterceptor")
    public MethodInterceptor ticketCorrelationRetryInterceptor(
            @Qualifier("ticketCorrelationDlqRepublishRecoverer") MessageRecoverer recoverer,
            @Value("${app.incidents.correlation.retry.max-attempts:3}") int maxAttempts,
            @Value("${app.incidents.correlation.retry.initial-interval:1s}") Duration initialInterval,
            @Value("${app.incidents.correlation.retry.multiplier:2.0}") double multiplier,
            @Value("${app.incidents.correlation.retry.max-interval:5s}") Duration maxInterval) {
        if (maxAttempts < 1) throw new IllegalArgumentException("Incident correlation max attempts must be positive");
        return RetryInterceptorBuilder.stateless().maxRetries(maxAttempts - 1)
                .backOffOptions(initialInterval.toMillis(), multiplier, maxInterval.toMillis())
                .configureRetryPolicy(policy -> policy.includes(AiProviderTransientException.class,
                        TransientDataAccessException.class, RecoverableDataAccessException.class,
                        DataAccessResourceFailureException.class))
                .recoverer(recoverer).build();
    }

    @Bean("ticketCorrelationListenerContainerFactory")
    public SimpleRabbitListenerContainerFactory ticketCorrelationListenerContainerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer, ConnectionFactory connectionFactory,
            @Qualifier("ticketCorrelationRetryInterceptor") MethodInterceptor retryInterceptor) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connectionFactory); factory.setAdviceChain(retryInterceptor);
        factory.setDefaultRequeueRejected(true); return factory;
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
