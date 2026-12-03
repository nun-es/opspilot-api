package com.opspilot.storage.s3;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.http.apache5.Apache5HttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.retries.StandardRetryStrategy;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.time.Duration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(S3Properties.class)
public class S3Config {

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(
            prefix = "opspilot.aws.s3",
            name = "enabled",
            havingValue = "true"
    )
    public S3Client s3Client(
            S3Properties properties,
            DefaultCredentialsProvider awsCredentialsProvider
    ) {
        return S3Client.builder()
                .region(Region.of(properties.region()))
                .credentialsProvider(awsCredentialsProvider)
                .httpClientBuilder(Apache5HttpClient.builder()
                        .connectionTimeout(Duration.ofSeconds(2))
                        .connectionAcquisitionTimeout(Duration.ofSeconds(2))
                        .socketTimeout(Duration.ofSeconds(25)))
                .overrideConfiguration(config -> config
                        .apiCallAttemptTimeout(Duration.ofSeconds(5))
                        .apiCallTimeout(Duration.ofSeconds(15))
                        .retryStrategy(StandardRetryStrategy.builder()
                                .maxAttempts(3)
                                .build()))
                .build();
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(
            prefix = "opspilot.aws.s3",
            name = "enabled",
            havingValue = "true"
    )
    public S3Presigner s3Presigner(
            S3Properties properties,
            DefaultCredentialsProvider awsCredentialsProvider
    ) {
        return S3Presigner.builder()
                .region(Region.of(properties.region()))
                .credentialsProvider(awsCredentialsProvider)
                .build();
    }
}