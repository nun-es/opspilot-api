package com.opspilot.messaging.sqs;

public class SqsPublicationException extends RuntimeException {

    private final FailureType failureType;
    private final Integer statusCode;
    private final String awsErrorCode;

    public SqsPublicationException(
            FailureType failureType,
            Integer statusCode,
            String awsErrorCode
    ) {
        super("SQS publication failed: " + failureType);
        this.failureType = failureType;
        this.statusCode = statusCode;
        this.awsErrorCode = awsErrorCode;
    }

    public FailureType getFailureType() {
        return failureType;
    }

    public Integer getStatusCode() {
        return statusCode;
    }

    public String getAwsErrorCode() {
        return awsErrorCode;
    }

    public enum FailureType {
        AUTHENTICATION,
        AUTHORIZATION,
        CONFIGURATION,
        CONNECTIVITY,
        SERVICE,
        SERIALIZATION,
        CONFIRMATION
    }
}
