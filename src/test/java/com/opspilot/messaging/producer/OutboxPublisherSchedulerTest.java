package com.opspilot.messaging.producer;

import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class OutboxPublisherSchedulerTest {

    private final OutboxPublisher publisher = mock(OutboxPublisher.class);
    private final OutboxCleanup cleanup = mock(OutboxCleanup.class);
    private final OutboxPublisherScheduler scheduler = new OutboxPublisherScheduler(publisher, cleanup);

    @Test
    void delegatesScheduledPublication() {
        scheduler.publishPendingEvents();

        verify(publisher).publishPendingEvents();
        verifyNoInteractions(cleanup);
    }

    @Test
    void delegatesScheduledCleanup() {
        scheduler.deletePublishedEvents();

        verify(cleanup).deletePublishedEvents();
        verifyNoInteractions(publisher);
    }
}
