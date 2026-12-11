package com.opspilot.messaging.producer;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        name = "app.outbox.scheduling-enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class OutboxPublisherScheduler {

    private final OutboxPublisher outboxPublisher;
    private final OutboxCleanup outboxCleanup;

    public OutboxPublisherScheduler(OutboxPublisher outboxPublisher, OutboxCleanup outboxCleanup) {
        this.outboxPublisher = outboxPublisher;
        this.outboxCleanup = outboxCleanup;
    }

    @Scheduled(fixedDelayString = "${app.outbox.publish-interval-ms:1000}")
    public void publishPendingEvents() {
        outboxPublisher.publishPendingEvents();
    }

    @Scheduled(
            initialDelayString = "${app.outbox.cleanup.interval-ms:3600000}",
            fixedDelayString = "${app.outbox.cleanup.interval-ms:3600000}"
    )
    public void deletePublishedEvents() {
        outboxCleanup.deletePublishedEvents();
    }
}
