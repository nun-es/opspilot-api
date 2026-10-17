package com.opspilot.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Getter
@Entity
@Table(
        name = "ticket_sla_alerts",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_sla_alert_cycle",
                columnNames = {
                        "tenant_id",
                        "ticket_id",
                        "kind",
                        "due_at"
                }
        )
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TicketSlaAlert implements TenantScoped {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "tenant_id",
            nullable = false,
            updatable = false,
            foreignKey = @ForeignKey(name = "fk_sla_alert_tenant")
    )
    private Tenant tenant;
    @Column(name = "ticket_id", nullable = false)
    private UUID ticketId;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumns(
            value = {
                    @JoinColumn(
                            name = "ticket_id",
                            referencedColumnName = "id",
                            insertable = false,
                            updatable = false
                    ),
                    @JoinColumn(
                            name = "tenant_id",
                            referencedColumnName = "tenant_id",
                            insertable = false,
                            updatable = false
                    )
            },
            foreignKey = @ForeignKey(name = "fk_sla_alert_ticket")
    )
    private Ticket ticket;
    @Column(name = "recipient_user_id", nullable = false)
    private UUID recipientUserId;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumns(
            value = {
                    @JoinColumn(
                            name = "recipient_user_id",
                            referencedColumnName = "id",
                            insertable = false,
                            updatable = false
                    ),
                    @JoinColumn(
                            name = "tenant_id",
                            referencedColumnName = "tenant_id",
                            insertable = false,
                            updatable = false
                    )
            },
            foreignKey = @ForeignKey(name = "fk_sla_alert_recipient")
    )
    private User recipientUser;
    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 32)
    private Kind kind;
    @Column(name = "due_at", nullable = false)
    private Instant dueAt;
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status;
    @Column(name = "last_published_at")
    private Instant lastPublishedAt;
    @Column(name = "delivered_at")
    private Instant deliveredAt;
    @Column(name = "failed_at")
    private Instant failedAt;
    @Column(name = "failure_reason", length = 1000)
    private String failureReason;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public TicketSlaAlert(
            Ticket ticket,
            User recipientUser,
            Kind kind,
            Instant dueAt
    ) {
        this.ticket = Objects.requireNonNull(ticket);
        this.recipientUser = Objects.requireNonNull(recipientUser);
        this.kind = Objects.requireNonNull(kind);
        this.dueAt = Objects.requireNonNull(dueAt);

        this.tenant = ticket.getTenant();
        validateSameTenant(recipientUser);

        this.ticketId = Objects.requireNonNull(ticket.getId());
        this.recipientUserId = Objects.requireNonNull(recipientUser.getId());
        this.status = Status.PENDING;
    }

    public void markPublished(Instant publishedAt) {
        this.lastPublishedAt = Objects.requireNonNull(publishedAt);
    }

    public void markDelivered(Instant deliveredAt) {
        if (status != Status.PENDING) {
            return;
        }

        this.status = Status.DELIVERED;
        this.deliveredAt = Objects.requireNonNull(deliveredAt);
    }

    public void markFailed(Instant failedAt, String failureReason) {
        if (status == Status.PENDING) {
            status = Status.FAILED;
            this.failedAt = Objects.requireNonNull(failedAt);
            this.failureReason = truncate(failureReason);
        }
    }

    public void markSkipped() {
        if (status == Status.PENDING) {
            this.status = Status.SKIPPED;
        }
    }

    public void reassignRecipient(User recipientUser) {
        Objects.requireNonNull(recipientUser);
        validateSameTenant(recipientUser);
        this.recipientUser = recipientUser;
        this.recipientUserId = Objects.requireNonNull(recipientUser.getId());
    }

    private String truncate(String value) {
        if (value == null || value.isBlank()) {
            return "Unknown processing failure";
        }
        return value.length() <= 1000 ? value : value.substring(0, 1000);
    }

    @PrePersist
    private void prePersist() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public enum Kind {
        FIRST_RESPONSE_WARNING,
        FIRST_RESPONSE_BREACH,
        RESOLUTION_WARNING,
        RESOLUTION_BREACH
    }

    public enum Status {
        PENDING,
        DELIVERED,
        SKIPPED,
        FAILED
    }
}
