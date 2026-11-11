package com.opspilot.messaging.config;

import com.opspilot.messaging.sqs.consumer.SqsConsumerStartupValidator;
import com.opspilot.messaging.sqs.consumer.SqsTicketCreatedConsumer;
import com.opspilot.messaging.sqs.consumer.SqsTicketCreatedContract;
import com.opspilot.messaging.sqs.consumer.SqsTicketCreatedMessageHandler;
import com.opspilot.messaging.sqs.consumer.SqsVisibilityManager;
import com.opspilot.service.TicketAiAnalysisPersistenceService;
import com.opspilot.service.TicketAiService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.services.sqs.SqsClient;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SqsConsumerProperties.class)
@ConditionalOnProperty(
        prefix = "opspilot.aws.sqs.consumer",
        name = "enabled",
        havingValue = "true"
)
public class SqsConsumerConfig {

    @Bean(name = "sqsVisibilityScheduler", destroyMethod = "shutdownNow")
    public ScheduledExecutorService sqsVisibilityScheduler() {
        return Executors.newSingleThreadScheduledExecutor(
                Thread.ofPlatform()
                        .name("opspilot-sqs-visibility-extender")
                        .daemon(true)
                        .factory()
        );
    }

    @Bean
    public SqsTicketCreatedContract sqsTicketCreatedContract(
            ObjectMapper objectMapper
    ) {
        return new SqsTicketCreatedContract(objectMapper);
    }

    @Bean
    public SqsVisibilityManager sqsVisibilityManager(
            SqsClient sqsClient,
            SqsProperties sqsProperties,
            SqsConsumerProperties consumerProperties,
            @Qualifier("sqsVisibilityScheduler")
            ScheduledExecutorService scheduler
    ) {
        return new SqsVisibilityManager(
                sqsClient,
                sqsProperties,
                consumerProperties,
                scheduler
        );
    }

    @Bean
    public SqsTicketCreatedMessageHandler sqsTicketCreatedMessageHandler(
            SqsClient sqsClient,
            SqsProperties sqsProperties,
            SqsConsumerProperties consumerProperties,
            SqsTicketCreatedContract contract,
            SqsVisibilityManager visibilityManager,
            TicketAiService ticketAiService,
            TicketAiAnalysisPersistenceService persistenceService
    ) {
        return new SqsTicketCreatedMessageHandler(
                sqsClient,
                sqsProperties,
                consumerProperties,
                contract,
                visibilityManager,
                ticketAiService,
                persistenceService
        );
    }

    @Bean
    public SqsTicketCreatedConsumer sqsTicketCreatedConsumer(
            SqsClient sqsClient,
            SqsProperties sqsProperties,
            SqsConsumerProperties consumerProperties,
            SqsTicketCreatedMessageHandler messageHandler,
            ObjectMapper objectMapper,
            @Value("${app.ai.processing-lease-duration:6m}") Duration processingLease
    ) {
        SqsConsumerStartupValidator.validate(sqsClient, sqsProperties,
                consumerProperties, processingLease, objectMapper);
        return new SqsTicketCreatedConsumer(
                sqsClient,
                sqsProperties,
                consumerProperties,
                messageHandler
        );
    }
}
