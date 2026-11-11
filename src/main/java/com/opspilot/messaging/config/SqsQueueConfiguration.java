package com.opspilot.messaging.config;

import java.net.URI;

public final class SqsQueueConfiguration {
    private SqsQueueConfiguration() {
    }

    public static URI requireStandardQueue(SqsProperties properties) {
        try {
            URI uri = URI.create(properties.queueUrl());
            if (!"https".equals(uri.getScheme()) || uri.getHost() == null
                    || uri.getUserInfo() != null || uri.getQuery() != null
                    || uri.getFragment() != null || uri.getPort() != -1
                    || !uri.getPath().matches("/[0-9]{12}/[A-Za-z0-9_-]{1,80}")
                    || properties.region() == null || properties.region().isBlank()
                    || (!uri.getHost().equals("sqs." + properties.region() + ".amazonaws.com")
                    && !uri.getHost().equals("sqs." + properties.region() + ".amazonaws.com.cn"))) {
                throw new IllegalArgumentException();
            }
            return uri;
        } catch (RuntimeException failure) {
            throw new IllegalStateException("SQS requires a valid HTTPS Standard queue URL matching its region "
                    + "(opspilot.aws.sqs.queue-url and region)");
        }
    }
}
