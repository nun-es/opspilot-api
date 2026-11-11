package com.opspilot.messaging.sqs.consumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.ChangeMessageVisibilityRequest;

import java.util.UUID;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SqsVisibilityManagerTest {

    private SqsClient sqsClient;
    private ScheduledExecutorService scheduler;
    private ScheduledFuture<?> scheduledFuture;
    private AtomicLong nanoTime;
    private SqsVisibilityManager manager;

    @BeforeEach
    void setUp() {
        sqsClient = mock(SqsClient.class);
        scheduler = mock(ScheduledExecutorService.class);
        scheduledFuture = mock(ScheduledFuture.class);
        doReturn(scheduledFuture).when(scheduler).scheduleAtFixedRate(
                any(Runnable.class),
                anyLong(),
                anyLong(),
                any(TimeUnit.class)
        );
        nanoTime = new AtomicLong(1_000);
        manager = new SqsVisibilityManager(
                sqsClient,
                SqsTicketCreatedMessageHandlerTest.sqsProperties(),
                SqsTicketCreatedMessageHandlerTest.consumerProperties(),
                scheduler,
                nanoTime::get
        );
    }

    @Test
    void shouldExtendVisibilityAndStopAtConfiguredTimeBudget() {
        SqsVisibilityManager.VisibilityLease lease = manager.start(
                "receipt-handle",
                UUID.randomUUID()
        );
        ArgumentCaptor<Runnable> extension = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).scheduleAtFixedRate(
                extension.capture(),
                eq(60_000L),
                eq(60_000L),
                eq(TimeUnit.MILLISECONDS)
        );

        extension.getValue().run();

        ArgumentCaptor<ChangeMessageVisibilityRequest> request =
                ArgumentCaptor.forClass(ChangeMessageVisibilityRequest.class);
        verify(sqsClient).changeMessageVisibility(request.capture());
        assertEquals("receipt-handle", request.getValue().receiptHandle());
        assertEquals(120, request.getValue().visibilityTimeout());
        lease.verifyAcknowledgementAllowed();

        nanoTime.addAndGet(java.time.Duration.ofMinutes(5).toNanos());
        extension.getValue().run();

        assertThrows(
                SqsVisibilityException.class,
                lease::verifyAcknowledgementAllowed
        );
        verify(sqsClient, times(1)).changeMessageVisibility(any(
                ChangeMessageVisibilityRequest.class
        ));
        lease.close();
        verify(scheduledFuture).cancel(false);
    }

    @Test
    void shouldPreventDeleteWhenVisibilityExtensionFails() {
        SqsVisibilityManager.VisibilityLease lease = manager.start(
                "receipt-handle",
                UUID.randomUUID()
        );
        ArgumentCaptor<Runnable> extension = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).scheduleAtFixedRate(
                extension.capture(),
                anyLong(),
                anyLong(),
                any(TimeUnit.class)
        );
        doThrow(software.amazon.awssdk.core.exception.ApiCallTimeoutException.create(10_000L))
                .when(sqsClient)
                .changeMessageVisibility(any(ChangeMessageVisibilityRequest.class));

        extension.getValue().run();

        assertThrows(
                SqsVisibilityException.class,
                lease::verifyAcknowledgementAllowed
        );
    }
    @Test
    void delayedSchedulerMustNotAcknowledgeExpiredVisibility() {
        var lease = manager.start("receipt", UUID.randomUUID());
        nanoTime.addAndGet(java.time.Duration.ofSeconds(121).toNanos());
        assertThrows(SqsVisibilityException.class, lease::verifyAcknowledgementAllowed);
        lease.close();
    }

}
