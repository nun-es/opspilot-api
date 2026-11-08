package com.opspilot.messaging.sqs;

import com.opspilot.messaging.config.SqsProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;

@Slf4j
public class SqsAccessVerificationRunner implements ApplicationRunner {

    private final SqsAccessVerifier verifier;
    private final SqsProperties properties;

    public SqsAccessVerificationRunner(
            SqsAccessVerifier verifier,
            SqsProperties properties
    ) {
        this.verifier = verifier;
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            SqsAccessVerifier.VerificationResult result = verifier.verify();
            log.info(
                    "SQS access verified. queue={}, region={}, visibilityTimeoutSeconds={}, "
                            + "receiveMessageWaitTimeSeconds={}, serverSideEncryptionEnabled={}, "
                            + "deadLetterQueueConfigured={}",
                    result.queueName(),
                    properties.region(),
                    result.visibilityTimeoutSeconds(),
                    result.receiveMessageWaitTimeSeconds(),
                    result.serverSideEncryptionEnabled(),
                    result.deadLetterQueueConfigured()
            );
        } catch (SqsAccessVerificationException exception) {
            log.error(
                    "SQS access verification failed. failureType={}, httpStatus={}, awsErrorCode={}",
                    exception.getFailureType(),
                    exception.getStatusCode(),
                    exception.getAwsErrorCode()
            );
            throw exception;
        }
    }
}
