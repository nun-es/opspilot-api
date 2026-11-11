package com.opspilot.messaging.config;

import com.opspilot.messaging.sqs.SqsTicketCreatedProducer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(TicketCreatedMessagingProperties.class)
public class TicketCreatedMessagingConfig {
    @Bean
    @ConditionalOnProperty(prefix = "opspilot.messaging.ticket-created", name = "provider", havingValue = "sqs")
    public SmartInitializingSingleton validatedSqsProducerConfiguration(
            ObjectProvider<SqsProperties> sqsProperties,
            ObjectProvider<SqsTicketCreatedProducer> producer) {
        return () -> {
            SqsProperties properties = sqsProperties.getIfAvailable();
            if (properties == null || !properties.enabled()) {
                throw new IllegalStateException("TicketCreated provider SQS requires opspilot.aws.sqs.enabled=true");
            }
            SqsQueueConfiguration.requireStandardQueue(properties);
            if (producer.getIfAvailable() == null) {
                throw new IllegalStateException("TicketCreated provider SQS requires SqsTicketCreatedProducer");
            }
        };
    }
}
