package com.opspilot.messaging.sqs.consumer;

import com.opspilot.messaging.config.SqsConsumerProperties;
import com.opspilot.messaging.config.SqsProperties;
import com.opspilot.messaging.config.SqsTimeouts;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.SmartLifecycle;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;
import software.amazon.awssdk.services.sqs.model.SqsException;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
public class SqsTicketCreatedConsumer implements SmartLifecycle {

    private final SqsClient sqsClient;
    private final SqsProperties sqsProperties;
    private final SqsConsumerProperties consumerProperties;
    private final SqsTicketCreatedMessageHandler messageHandler;
    private final AtomicBoolean running = new AtomicBoolean();

    private volatile ExecutorService pollingExecutor;

    public SqsTicketCreatedConsumer(
            SqsClient sqsClient,
            SqsProperties sqsProperties,
            SqsConsumerProperties consumerProperties,
            SqsTicketCreatedMessageHandler messageHandler
    ) {
        this.sqsClient = sqsClient;
        this.sqsProperties = sqsProperties;
        this.consumerProperties = consumerProperties;
        this.messageHandler = messageHandler;
    }

    @Override
    public synchronized void start() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        pollingExecutor = Executors.newSingleThreadExecutor(
                Thread.ofPlatform()
                        .name("opspilot-sqs-ticket-created-poller")
                        .daemon(true)
                        .factory()
        );
        pollingExecutor.submit(this::pollLoop);
        log.info(
                "SQS TicketCreated consumer started. waitTimeSeconds={}, concurrency=1",
                consumerProperties.waitTimeSeconds()
        );
    }

    @Override
    public synchronized void stop() {
        if (!running.compareAndSet(true, false)) {
            return;
        }
        ExecutorService executor = pollingExecutor;
        pollingExecutor = null;
        if (executor != null) {
            executor.shutdownNow();
            awaitTermination(executor);
        }
        log.info("SQS TicketCreated consumer stopped");
    }

    @Override
    public boolean isRunning() {
        return running.get();
    }

    @Override
    public boolean isAutoStartup() {
        return true;
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE - 100;
    }

    private void pollLoop() {
        ReceiveMessageRequest request = ReceiveMessageRequest.builder()
                .queueUrl(sqsProperties.queueUrl())
                .overrideConfiguration(SqsTimeouts.RECEIVE.override())
                .waitTimeSeconds(consumerProperties.waitTimeSeconds())
                .visibilityTimeout(
                        consumerProperties.visibilityTimeoutSeconds()
                )
                .maxNumberOfMessages(1)
                .messageAttributeNames("All")
                .messageSystemAttributeNames(
                        MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT
                )
                .build();
        Duration backoff = consumerProperties.errorBackoffInitial();

        while (running.get()) {
            try {
                ReceiveMessageResponse response = sqsClient.receiveMessage(request);
                backoff = consumerProperties.errorBackoffInitial();
                List<software.amazon.awssdk.services.sqs.model.Message> messages =
                        response == null ? List.of() : response.messages();
                for (var message : messages) {
                    if (!running.get()) {
                        return;
                    }
                    try {
                        messageHandler.handle(message);
                    } catch (RuntimeException failure) {
                        // The handler deliberately leaves the message undeleted.
                        log.debug(
                                "SQS message will become visible again or move to DLQ. "
                                        + "failure={}",
                                failure.getClass().getSimpleName()
                        );
                    }
                }
            } catch (SqsException failure) {
                if (running.get()) {
                    log.warn(
                            "SQS receive failed; polling backoff scheduled. "
                                    + "statusCode={}, awsErrorCode={}, retryIn={}",
                            failure.statusCode(),
                            safeErrorCode(failure),
                            backoff
                    );
                    sleep(backoff);
                    backoff = nextBackoff(backoff);
                }
            } catch (SdkClientException failure) {
                if (running.get()) {
                    log.warn(
                            "SQS receive failed; polling backoff scheduled. "
                                    + "failure={}, retryIn={}",
                            failure.getClass().getSimpleName(),
                            backoff
                    );
                    sleep(backoff);
                    backoff = nextBackoff(backoff);
                }
            } catch (RuntimeException failure) {
                if (running.get()) {
                    log.error(
                            "Unexpected SQS polling failure; polling continues after backoff. "
                                    + "failure={}, retryIn={}",
                            failure.getClass().getSimpleName(),
                            backoff
                    );
                    sleep(backoff);
                    backoff = nextBackoff(backoff);
                }
            }
        }
    }

    private Duration nextBackoff(Duration current) {
        long doubled;
        try {
            doubled = Math.multiplyExact(current.toMillis(), 2L);
        } catch (ArithmeticException exception) {
            doubled = Long.MAX_VALUE;
        }
        return Duration.ofMillis(Math.min(
                doubled,
                consumerProperties.errorBackoffMax().toMillis()
        ));
    }

    private void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private void awaitTermination(ExecutorService executor) {
        try {
            executor.awaitTermination(
                    consumerProperties.shutdownTimeout().toMillis(),
                    TimeUnit.MILLISECONDS
            );
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private String safeErrorCode(SqsException failure) {
        String errorCode = failure.awsErrorDetails() == null
                ? null
                : failure.awsErrorDetails().errorCode();
        if (errorCode == null
                || !errorCode.matches("[A-Za-z0-9._-]{1,100}")) {
            return "Unknown";
        }
        return errorCode;
    }
}
