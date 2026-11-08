package com.opspilot.messaging.producer;

import com.opspilot.messaging.config.OutboxDestination;
import com.opspilot.model.OutboxEvent;
import com.opspilot.repository.OutboxEventRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
public class OutboxPublisher {

    private final OutboxEventRepository repository;
    private final Map<OutboxDestination, TicketCreatedPublisher> publishers;
    private final int batchSize;
    private final Duration retryInitialInterval;
    private final double retryMultiplier;
    private final Duration retryMaxInterval;

    public OutboxPublisher(
            OutboxEventRepository repository,
            List<TicketCreatedPublisher> ticketCreatedPublishers,
            @Value("${app.outbox.batch-size:100}") int batchSize,
            @Value("${app.outbox.retry.initial-interval:1s}") Duration retryInitialInterval,
            @Value("${app.outbox.retry.multiplier:2.0}") double retryMultiplier,
            @Value("${app.outbox.retry.max-interval:1m}") Duration retryMaxInterval
    ) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("Outbox batch size must be positive");
        }
        if (retryInitialInterval.isNegative() || retryInitialInterval.isZero()) {
            throw new IllegalArgumentException("Outbox retry interval must be positive");
        }
        if (retryMultiplier < 1.0) {
            throw new IllegalArgumentException("Outbox retry multiplier must be at least 1");
        }
        if (retryMaxInterval.compareTo(retryInitialInterval) < 0) {
            throw new IllegalArgumentException(
                    "Outbox maximum retry interval must not be smaller than initial interval"
            );
        }
        this.repository = repository;
        this.publishers = publishersByDestination(ticketCreatedPublishers);
        this.batchSize = batchSize;
        this.retryInitialInterval = retryInitialInterval;
        this.retryMultiplier = retryMultiplier;
        this.retryMaxInterval = retryMaxInterval;
    }

    @Transactional
    public void publishPendingEvents() {
        Instant now = Instant.now();
        List<OutboxEvent> events = repository.lockPendingForPublication(
                now,
                batchSize
        );

        for (OutboxEvent event : events) {
            publish(event, now);
        }
    }

    private void publish(OutboxEvent event, Instant now) {
        try {
            if (!OutboxEvent.TICKET_CREATED.equals(event.getEventType())) {
                throw new IllegalStateException(
                        "Unsupported outbox event type: " + event.getEventType()
                );
            }
            TicketCreatedPublisher publisher = publisherFor(event.getDestination());
            publisher.publish(
                    event.getId(),
                    event.toTicketCreatedEvent()
            );
            event.markPublished(now);
            log.info(
                    "Outbox event published. eventId={}, type={}, destination={}, "
                            + "aggregateId={}",
                    event.getId(),
                    event.getEventType(),
                    event.getDestination(),
                    event.getAggregateId()
            );
        } catch (RuntimeException failure) {
            Duration retryDelay = retryDelay(event.getAttempts());
            event.markFailed(now.plus(retryDelay), failure);
            log.warn(
                    "Outbox publication failed; retry scheduled. eventId={}, type={}, "
                            + "destination={}, failure={}, attempt={}, retryIn={}",
                    event.getId(),
                    event.getEventType(),
                    event.getDestination(),
                    failure.getClass().getSimpleName(),
                    event.getAttempts(),
                    retryDelay
            );
        }
    }

    private TicketCreatedPublisher publisherFor(OutboxDestination destination) {
        TicketCreatedPublisher publisher = publishers.get(destination);
        if (publisher == null) {
            throw new IllegalStateException(
                    "No TicketCreated publisher configured for " + destination
            );
        }
        return publisher;
    }

    private Map<OutboxDestination, TicketCreatedPublisher> publishersByDestination(
            List<TicketCreatedPublisher> candidates
    ) {
        EnumMap<OutboxDestination, TicketCreatedPublisher> mapped =
                new EnumMap<>(OutboxDestination.class);
        for (TicketCreatedPublisher candidate : candidates) {
            TicketCreatedPublisher previous = mapped.put(
                    candidate.destination(),
                    candidate
            );
            if (previous != null) {
                throw new IllegalStateException(
                        "Multiple TicketCreated publishers configured for "
                                + candidate.destination()
                );
            }
        }
        return Map.copyOf(mapped);
    }

    private Duration retryDelay(int previousAttempts) {
        double delayMillis = retryInitialInterval.toMillis()
                * Math.pow(retryMultiplier, previousAttempts);
        long cappedMillis = (long) Math.min(
                delayMillis,
                retryMaxInterval.toMillis()
        );
        return Duration.ofMillis(cappedMillis);
    }
}
