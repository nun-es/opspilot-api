package com.opspilot.messaging.config;

import software.amazon.awssdk.awscore.AwsRequestOverrideConfiguration;

import java.time.Duration;

/** Budgets include SDK retries; a single shared HTTP client serves all operations. */
public enum SqsTimeouts {
    SEND(5, 15), RECEIVE(25, 55), DELETE(5, 15), VISIBILITY(3, 10), ATTRIBUTES(5, 15);

    private final Duration attempt;
    private final Duration total;

    SqsTimeouts(long attemptSeconds, long totalSeconds) {
        attempt = Duration.ofSeconds(attemptSeconds);
        total = Duration.ofSeconds(totalSeconds);
    }

    public Duration total() {
        return total;
    }

    public AwsRequestOverrideConfiguration override() {
        return AwsRequestOverrideConfiguration.builder()
                .apiCallAttemptTimeout(attempt)
                .apiCallTimeout(total)
                .build();
    }
}
