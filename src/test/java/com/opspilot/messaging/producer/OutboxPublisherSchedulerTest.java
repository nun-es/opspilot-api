package com.opspilot.messaging.producer;

import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class OutboxPublisherSchedulerTest {

    @Test
    void delegatesScheduledPublication() {
        OutboxPublisher publisher = mock(OutboxPublisher.class);
        OutboxPublisherScheduler scheduler = new OutboxPublisherScheduler(publisher);

        scheduler.publishPendingEvents();

        verify(publisher).publishPendingEvents();
    }
}
