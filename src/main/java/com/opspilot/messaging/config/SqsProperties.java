package com.opspilot.messaging.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "opspilot.aws.sqs")
public record SqsProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("us-east-1") String region,
        @DefaultValue("") String queueUrl,
        @DefaultValue("false") boolean verifyOnStartup
) {
}
