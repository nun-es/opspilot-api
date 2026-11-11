package com.opspilot.messaging.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

@ConfigurationProperties(prefix = "opspilot.aws.sqs.consumer")
public record SqsConsumerProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("20s") Duration waitTime,
        @DefaultValue("120s") Duration visibilityTimeout,
        @DefaultValue("60s") Duration visibilityExtensionInterval,
        @DefaultValue("5m") Duration maxProcessingDuration,
        @DefaultValue("1s") Duration errorBackoffInitial,
        @DefaultValue("30s") Duration errorBackoffMax,
        @DefaultValue("5s") Duration shutdownTimeout,
        @DefaultValue("5") int dlqMaxReceiveCount
) {

    public SqsConsumerProperties {
        requireRange(waitTime, Duration.ZERO, Duration.ofSeconds(20), "wait time");
        requireRange(
                visibilityTimeout,
                Duration.ofSeconds(1),
                Duration.ofHours(12),
                "visibility timeout"
        );
        if (waitTime.getNano() != 0 || visibilityTimeout.getNano() != 0) {
            throw new IllegalArgumentException("SQS wait time and visibility timeout must use whole seconds");
        }
        requirePositive(visibilityExtensionInterval, "visibility extension interval");
        requirePositive(maxProcessingDuration, "maximum processing duration");
        requirePositive(errorBackoffInitial, "initial error backoff");
        requirePositive(errorBackoffMax, "maximum error backoff");
        requirePositive(shutdownTimeout, "shutdown timeout");
        if (visibilityExtensionInterval.compareTo(visibilityTimeout) >= 0) {
            throw new IllegalArgumentException(
                    "SQS visibility extension interval must be shorter than its timeout"
            );
        }
        if (maxProcessingDuration.compareTo(visibilityTimeout) <= 0) {
            throw new IllegalArgumentException(
                    "SQS maximum processing duration must exceed its visibility timeout"
            );
        }
        if (errorBackoffMax.compareTo(errorBackoffInitial) < 0) {
            throw new IllegalArgumentException(
                    "SQS maximum error backoff must not be smaller than its initial value"
            );
        }
        if (dlqMaxReceiveCount < 1) {
            throw new IllegalArgumentException(
                    "SQS DLQ maximum receive count must be positive"
            );
        }
    }

    public int waitTimeSeconds() {
        return Math.toIntExact(waitTime.toSeconds());
    }

    public int visibilityTimeoutSeconds() {
        return Math.toIntExact(visibilityTimeout.toSeconds());
    }

    private static void requirePositive(Duration value, String name) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException("SQS " + name + " must be positive");
        }
    }

    private static void requireRange(
            Duration value,
            Duration minimum,
            Duration maximum,
            String name
    ) {
        if (value == null
                || value.compareTo(minimum) < 0
                || value.compareTo(maximum) > 0) {
            throw new IllegalArgumentException(
                    "SQS " + name + " must be between " + minimum + " and " + maximum
            );
        }
    }
}
