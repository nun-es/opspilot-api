package com.opspilot.messaging.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class TicketCreatedMessagingConfigTest {

    private final ApplicationContextRunner contextRunner =
            new ApplicationContextRunner()
                    .withUserConfiguration(TicketCreatedMessagingConfig.class);

    @Test
    void shouldUseRabbitMqByDefault() {
        contextRunner.run(context -> assertThat(context)
                .getBean(TicketCreatedMessagingProperties.class)
                .extracting(TicketCreatedMessagingProperties::provider)
                .isEqualTo(OutboxDestination.RABBITMQ));
    }

    @Test
    void shouldSelectSqsOnlyWhenExplicitlyConfigured() {
        contextRunner
                .withPropertyValues(
                        "opspilot.messaging.ticket-created.provider=sqs"
                )
                .run(context -> assertThat(context)
                        .getBean(TicketCreatedMessagingProperties.class)
                        .extracting(TicketCreatedMessagingProperties::provider)
                        .isEqualTo(OutboxDestination.SQS));
    }
}
