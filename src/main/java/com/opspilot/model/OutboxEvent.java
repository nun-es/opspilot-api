package com.opspilot.model;

import com.opspilot.messaging.config.OutboxDestination;
import com.opspilot.messaging.event.TicketCreatedEvent;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Getter
@Entity
@Table(name = "outbox_events")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OutboxEvent {

    public static final String TICKET_CREATED = "TICKET_CREATED";

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "aggregate_id", nullable = false, updatable = false)
    private UUID aggregateId;

    @Column(name = "event_type", nullable = false, updatable = false, length = 100)
    private String eventType;

    @Column(name = "destination", nullable = false, updatable = false, length = 20)
    @Enumerated(EnumType.STRING)
    private OutboxDestination destination;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false, updatable = false, columnDefinition = "jsonb")
    private Map<String, String> payload;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static OutboxEvent ticketCreated(
            TicketCreatedEvent event,
            OutboxDestination destination
    ) {
        Objects.requireNonNull(event);

        OutboxEvent outboxEvent = new OutboxEvent();
        outboxEvent.id = UUID.randomUUID();
        outboxEvent.tenantId = Objects.requireNonNull(event.tenantId());
        outboxEvent.aggregateId = Objects.requireNonNull(event.ticketId());
        outboxEvent.eventType = TICKET_CREATED;
        outboxEvent.destination = Objects.requireNonNull(destination);
        outboxEvent.payload = new HashMap<>(Map.of(
                "ticketId", event.ticketId().toString(),
                "tenantId", event.tenantId().toString()
        ));
        return outboxEvent;
    }

    public TicketCreatedEvent toTicketCreatedEvent() {
        if (!TICKET_CREATED.equals(eventType)) {
            throw new IllegalStateException("Unsupported outbox event type: " + eventType);
        }
        return new TicketCreatedEvent(
                UUID.fromString(requiredPayload("ticketId")),
                UUID.fromString(requiredPayload("tenantId"))
        );
    }

    public void markPublished(Instant publishedAt) {
        this.publishedAt = Objects.requireNonNull(publishedAt);
        this.lastError = null;
    }

    public void markFailed(Instant nextAttemptAt, Throwable failure) {
        this.attempts++;
        this.nextAttemptAt = Objects.requireNonNull(nextAttemptAt);
        this.lastError = truncate(failureDescription(failure));
    }

    @PrePersist
    private void prePersist() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
        if (nextAttemptAt == null) {
            nextAttemptAt = createdAt;
        }
    }

    private String requiredPayload(String key) {
        String value = payload.get(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing outbox payload field: " + key);
        }
        return value;
    }

    private String failureDescription(Throwable failure) {
        if (failure == null) {
            return "Unknown publication failure";
        }
        String message = failure.getMessage();
        return failure.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : ": " + message);
    }

    private String truncate(String value) {
        return value.length() <= 1000 ? value : value.substring(0, 1000);
    }
}
