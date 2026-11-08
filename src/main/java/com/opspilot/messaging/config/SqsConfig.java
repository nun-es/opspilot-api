package com.opspilot.messaging.config;

import com.opspilot.messaging.sqs.SqsAccessVerificationRunner;
import com.opspilot.messaging.sqs.SqsAccessVerifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({SqsProperties.class, SqsConsumerProperties.class})
public class SqsConfig {

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(
            prefix = "opspilot.aws.sqs",
            name = "enabled",
            havingValue = "true"
    )
    public DefaultCredentialsProvider sqsCredentialsProvider() {
        return DefaultCredentialsProvider.builder().build();
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(
            prefix = "opspilot.aws.sqs",
            name = "enabled",
            havingValue = "true"
    )
    public SqsClient sqsClient(
            SqsProperties properties,
            DefaultCredentialsProvider sqsCredentialsProvider
    ) {
        return SqsClient.builder()
                .region(Region.of(properties.region()))
                .credentialsProvider(sqsCredentialsProvider)
                .build();
    }

    @Bean
    @ConditionalOnProperty(
            prefix = "opspilot.aws.sqs",
            name = "enabled",
            havingValue = "true"
    )
    public SqsAccessVerifier sqsAccessVerifier(
            SqsClient sqsClient,
            SqsProperties properties
    ) {
        return new SqsAccessVerifier(sqsClient, properties);
    }

    @Bean
    @ConditionalOnProperty(
            prefix = "opspilot.aws.sqs",
            name = {"enabled", "verify-on-startup"},
            havingValue = "true"
    )
    public SqsAccessVerificationRunner sqsAccessVerificationRunner(
            SqsAccessVerifier verifier,
            SqsProperties properties
    ) {
        return new SqsAccessVerificationRunner(verifier, properties);
    }
}
