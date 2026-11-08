package com.opspilot.messaging.sqs.consumer;

public class SqsVisibilityException extends RuntimeException {

    public SqsVisibilityException(String reason) {
        super("SQS message visibility cannot be guaranteed: " + reason);
    }
}
