package com.opspilot.messaging.config;

import com.opspilot.config.AwsCredentialsConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class TicketCreatedMessagingConfigTest {

    private final ApplicationContextRunner contextRunner =
            new ApplicationContextRunner()
                    .withUserConfiguration(TicketCreatedMessagingConfig.class, AwsCredentialsConfig.class);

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
                .withUserConfiguration(SqsConfig.class)
                .withBean(com.opspilot.messaging.sqs.SqsTicketCreatedProducer.class,
                        () -> org.mockito.Mockito.mock(com.opspilot.messaging.sqs.SqsTicketCreatedProducer.class))
                .withPropertyValues(
                        "opspilot.messaging.ticket-created.provider=sqs",
                        "opspilot.aws.sqs.enabled=true",
                        "opspilot.aws.sqs.queue-url=https://sqs.us-east-1.amazonaws.com/123456789012/test"
                )
                .run(context -> assertThat(context)
                        .getBean(TicketCreatedMessagingProperties.class)
                        .extracting(TicketCreatedMessagingProperties::provider)
                        .isEqualTo(OutboxDestination.SQS));
    }
    @Test
    void shouldRejectSqsWhenIntegrationDisabled() {
        contextRunner.withUserConfiguration(SqsConfig.class)
                .withPropertyValues("opspilot.messaging.ticket-created.provider=sqs")
                .run(context -> assertThat(context.getStartupFailure())
                        .hasMessageContaining("TicketCreated provider SQS requires opspilot.aws.sqs.enabled=true"));
    }

    @Test
    void shouldRejectSqsWithoutProducer() {
        contextRunner.withUserConfiguration(SqsConfig.class)
                .withPropertyValues("opspilot.messaging.ticket-created.provider=sqs",
                        "opspilot.aws.sqs.enabled=true",
                        "opspilot.aws.sqs.queue-url=https://sqs.us-east-1.amazonaws.com/123456789012/test")
                .run(context -> assertThat(context.getStartupFailure())
                        .hasMessageContaining("TicketCreated provider SQS requires SqsTicketCreatedProducer"));
    }

    @Test
    void shouldRejectMissingQueueUrl() {
        contextRunner.withUserConfiguration(SqsConfig.class)
                .withPropertyValues("opspilot.messaging.ticket-created.provider=sqs", "opspilot.aws.sqs.enabled=true")
                .run(context -> assertThat(context.getStartupFailure()).isInstanceOf(IllegalStateException.class));
    }

}
