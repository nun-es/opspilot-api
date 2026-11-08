package com.opspilot.messaging.config;

import com.opspilot.messaging.sqs.consumer.SqsTicketCreatedConsumer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class SqsConsumerConfigTest {

    private final ApplicationContextRunner contextRunner =
            new ApplicationContextRunner()
                    .withUserConfiguration(SqsConfig.class, SqsConsumerConfig.class);

    @Test
    void shouldKeepConsumerAndAwsClientDisabledByDefault() {
        contextRunner.run(context -> {
            assertThat(context).doesNotHaveBean(SqsTicketCreatedConsumer.class);
            assertThat(context).hasSingleBean(SqsConsumerProperties.class);
            assertThat(context.getBean(SqsConsumerProperties.class).enabled())
                    .isFalse();
        });
    }
}
