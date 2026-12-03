package com.opspilot.storage.s3;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "opspilot.aws.s3")
public record S3Properties(
        boolean enabled,
        String region,
        String bucket
) {
}