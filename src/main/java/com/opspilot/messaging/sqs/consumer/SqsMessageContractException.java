package com.opspilot.messaging.sqs.consumer;

public class SqsMessageContractException extends RuntimeException {

    public SqsMessageContractException(String reason) {
        super("Invalid TicketCreated SQS message: " + reason);
    }
}
