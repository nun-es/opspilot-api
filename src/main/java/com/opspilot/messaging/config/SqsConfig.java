package com.opspilot.messaging.config;

import com.opspilot.messaging.sqs.SqsAccessVerificationRunner;
import com.opspilot.messaging.sqs.SqsAccessVerifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.http.apache5.Apache5HttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.retries.StandardRetryStrategy;
import software.amazon.awssdk.services.sqs.SqsClient;

import java.time.Duration;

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
                .httpClientBuilder(Apache5HttpClient.builder()
                        .connectionTimeout(Duration.ofSeconds(2))
                        .connectionAcquisitionTimeout(Duration.ofSeconds(2))
                        .socketTimeout(Duration.ofSeconds(25)))
                .overrideConfiguration(config -> config
                        .apiCallAttemptTimeout(Duration.ofSeconds(5))
                        .apiCallTimeout(Duration.ofSeconds(15))
                        .retryStrategy(StandardRetryStrategy.builder().maxAttempts(3).build()))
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
