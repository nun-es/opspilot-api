package com.opspilot.messaging.config;

import com.opspilot.config.AwsCredentialsConfig;
import com.opspilot.messaging.sqs.SqsAccessVerificationRunner;
import com.opspilot.messaging.sqs.SqsAccessVerifier;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;

import static org.assertj.core.api.Assertions.assertThat;

class SqsConfigTest {

    private final ApplicationContextRunner contextRunner =
            new ApplicationContextRunner()
                    .withUserConfiguration(SqsConfig.class);

    @Test
    void shouldKeepSqsClientDisabledByDefault() {
        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(SqsProperties.class);
            assertThat(context).hasSingleBean(SqsConsumerProperties.class);
            assertThat(context).doesNotHaveBean(SqsClient.class);
            assertThat(context).doesNotHaveBean(DefaultCredentialsProvider.class);
            assertThat(context).doesNotHaveBean(SqsAccessVerifier.class);
            assertThat(context).doesNotHaveBean(SqsAccessVerificationRunner.class);

            SqsProperties properties = context.getBean(SqsProperties.class);
            assertThat(properties.enabled()).isFalse();
            assertThat(properties.region()).isEqualTo("us-east-1");
            assertThat(properties.queueUrl()).isEmpty();
            assertThat(properties.verifyOnStartup()).isFalse();
            assertThat(context.getBean(SqsConsumerProperties.class).enabled())
                    .isFalse();
        });
    }

    @Test
    void shouldCreateSqsClientWithConfiguredRegionWithoutCallingAws() {
        contextRunner
                .withUserConfiguration(AwsCredentialsConfig.class)
                .withPropertyValues(
                        "opspilot.aws.sqs.enabled=true",
                        "opspilot.aws.sqs.region=us-east-1",
                        "opspilot.aws.sqs.queue-url=https://sqs.us-east-1.amazonaws.com/123456789012/test"
                )
                .run(context -> {
                    assertThat(context).hasSingleBean(DefaultCredentialsProvider.class);
                    assertThat(context).hasSingleBean(SqsClient.class);
                    assertThat(context).hasSingleBean(SqsAccessVerifier.class);
                    assertThat(context).doesNotHaveBean(SqsAccessVerificationRunner.class);

                    SqsClient client = context.getBean(SqsClient.class);
                    assertThat(client.serviceClientConfiguration().region())
                            .isEqualTo(Region.US_EAST_1);

                    SqsProperties properties = context.getBean(SqsProperties.class);
                    assertThat(properties.enabled()).isTrue();
                    assertThat(properties.queueUrl())
                            .isEqualTo("https://sqs.us-east-1.amazonaws.com/123456789012/test");
                });
    }

    @Test
    void shouldCreateExplicitVerificationRunnerOnlyWhenRequested() {
        contextRunner
                .withUserConfiguration(AwsCredentialsConfig.class)
                .withPropertyValues(
                        "opspilot.aws.sqs.enabled=true",
                        "opspilot.aws.sqs.verify-on-startup=true"
                )
                .run(context ->
                        assertThat(context).hasSingleBean(SqsAccessVerificationRunner.class)
                );
    }
}
