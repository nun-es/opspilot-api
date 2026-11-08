package com.opspilot.messaging.sqs.consumer;

import com.opspilot.messaging.config.SqsConsumerProperties;
import com.opspilot.messaging.config.SqsProperties;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.ChangeMessageVisibilityRequest;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;

@Slf4j
public class SqsVisibilityManager {

    private final SqsClient sqsClient;
    private final SqsProperties sqsProperties;
    private final SqsConsumerProperties consumerProperties;
    private final ScheduledExecutorService scheduler;
    private final LongSupplier nanoTime;

    public SqsVisibilityManager(
            SqsClient sqsClient,
            SqsProperties sqsProperties,
            SqsConsumerProperties consumerProperties,
            ScheduledExecutorService scheduler
    ) {
        this(
                sqsClient,
                sqsProperties,
                consumerProperties,
                scheduler,
                System::nanoTime
        );
    }

    SqsVisibilityManager(
            SqsClient sqsClient,
            SqsProperties sqsProperties,
            SqsConsumerProperties consumerProperties,
            ScheduledExecutorService scheduler,
            LongSupplier nanoTime
    ) {
        this.sqsClient = sqsClient;
        this.sqsProperties = sqsProperties;
        this.consumerProperties = consumerProperties;
        this.scheduler = scheduler;
        this.nanoTime = nanoTime;
    }

    public VisibilityLease start(
            String receiptHandle,
            UUID eventId
    ) {
        long deadline = saturatedAdd(
                nanoTime.getAsLong(),
                consumerProperties.maxProcessingDuration().toNanos()
        );
        AtomicBoolean budgetExpired = new AtomicBoolean();
        AtomicReference<RuntimeException> extensionFailure =
                new AtomicReference<>();

        Runnable extension = () -> {
            if (budgetExpired.get() || extensionFailure.get() != null) {
                return;
            }
            if (nanoTime.getAsLong() >= deadline) {
                budgetExpired.set(true);
                return;
            }
            try {
                sqsClient.changeMessageVisibility(
                        ChangeMessageVisibilityRequest.builder()
                                .queueUrl(sqsProperties.queueUrl())
                                .receiptHandle(receiptHandle)
                                .visibilityTimeout(
                                        consumerProperties.visibilityTimeoutSeconds()
                                )
                                .build()
                );
                log.debug(
                        "Extended SQS message visibility. eventId={}, visibilitySeconds={}",
                        eventId,
                        consumerProperties.visibilityTimeoutSeconds()
                );
            } catch (RuntimeException failure) {
                extensionFailure.compareAndSet(null, failure);
                log.warn(
                        "Could not extend SQS message visibility. eventId={}, failure={}",
                        eventId,
                        failure.getClass().getSimpleName()
                );
            }
        };

        Duration interval = consumerProperties.visibilityExtensionInterval();
        ScheduledFuture<?> future = scheduler.scheduleAtFixedRate(
                extension,
                interval.toMillis(),
                interval.toMillis(),
                TimeUnit.MILLISECONDS
        );
        return new VisibilityLease(
                future,
                deadline,
                budgetExpired,
                extensionFailure
        );
    }

    private long saturatedAdd(long left, long right) {
        try {
            return Math.addExact(left, right);
        } catch (ArithmeticException exception) {
            return Long.MAX_VALUE;
        }
    }

    public final class VisibilityLease implements AutoCloseable {

        private final ScheduledFuture<?> future;
        private final long deadline;
        private final AtomicBoolean budgetExpired;
        private final AtomicReference<RuntimeException> extensionFailure;

        private VisibilityLease(
                ScheduledFuture<?> future,
                long deadline,
                AtomicBoolean budgetExpired,
                AtomicReference<RuntimeException> extensionFailure
        ) {
            this.future = future;
            this.deadline = deadline;
            this.budgetExpired = budgetExpired;
            this.extensionFailure = extensionFailure;
        }

        public void verifyAcknowledgementAllowed() {
            if (budgetExpired.get() || nanoTime.getAsLong() >= deadline) {
                throw new SqsVisibilityException("processing time budget exceeded");
            }
            if (extensionFailure.get() != null) {
                throw new SqsVisibilityException("visibility extension failed");
            }
        }

        @Override
        public void close() {
            future.cancel(false);
        }
    }
}
