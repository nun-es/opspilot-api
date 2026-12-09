package com.opspilot.model;

import com.opspilot.enums.IncidentSeverity;
import com.opspilot.enums.IncidentStatus;
import com.opspilot.exception.InvalidIncidentStateException;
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
        name = "incidents",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_incidents_tenant_id",
                columnNames = {"tenant_id", "id"}
        )
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Incident implements TenantScoped {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false, updatable = false)
    private Tenant tenant;

    @Column(name = "tenant_id", insertable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "service_id")
    private UUID serviceId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumns({
            @JoinColumn(
                    name = "service_id",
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
    })
    private ManagedService service;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "correlation_explanation", columnDefinition = "TEXT")
    private String correlationExplanation;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private IncidentStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private IncidentSeverity severity;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "confirmed_by")
    private UUID confirmedById;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumns({
            @JoinColumn(
                    name = "confirmed_by",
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
    })
    private User confirmedBy;

    @Version
    private long version;

    public Incident(
            Tenant tenant,
            ManagedService service,
            String title,
            String description,
            String explanation
    ) {
        this.tenant = Objects.requireNonNull(tenant);
        validateSameTenant(service);
        this.service = service;
        this.serviceId = service == null ? null : service.getId();
        this.title = title;
        this.description = description;
        this.correlationExplanation = explanation;
        this.status = IncidentStatus.SUGGESTED;
        this.severity = IncidentSeverity.MEDIUM;
    }

    public void confirm(User actor) {
        requireStatus(IncidentStatus.SUGGESTED);
        validateSameTenant(actor);

        this.status = IncidentStatus.CONFIRMED;
        this.confirmedAt = Instant.now();
        this.confirmedBy = actor;
        this.confirmedById = actor.getId();
        touch();
    }

    public void reject() {
        requireStatus(IncidentStatus.SUGGESTED);

        this.status = IncidentStatus.REJECTED;
        touch();
    }

    public void changeSeverity(IncidentSeverity severity) {
        this.severity = Objects.requireNonNull(severity);
        touch();
    }

    public void transitionTo(IncidentStatus target) {
        if (target == status) {
            return;
        }
        if (!canTransitionTo(target)) {
            throw new InvalidIncidentStateException(
                    "Invalid incident transition from " + status + " to " + target);
        }

        this.status = target;
        this.resolvedAt = target == IncidentStatus.RESOLVED ? Instant.now() : null;
        touch();
    }

    /** Updates the generated text only while the incident is still a suggestion. */
    public void refreshSuggestion(String newDescription, String explanation) {
        if (status != IncidentStatus.SUGGESTED) {
            return;
        }

        this.description = newDescription;
        this.correlationExplanation = explanation;
        touch();
    }

    private boolean canTransitionTo(IncidentStatus target) {
        return switch (status) {
            // Confirmation and rejection require their own audited commands.
            case SUGGESTED, REJECTED -> false;
            case CONFIRMED -> target == IncidentStatus.INVESTIGATING
                    || target == IncidentStatus.RESOLVED;
            case INVESTIGATING -> target == IncidentStatus.RESOLVED
                    || target == IncidentStatus.CONFIRMED;
            case RESOLVED -> target == IncidentStatus.INVESTIGATING;
        };
    }

    private void requireStatus(IncidentStatus expected) {
        if (status != expected) {
            throw new InvalidIncidentStateException("Incident must be " + expected);
        }
    }

    private void touch() {
        updatedAt = Instant.now();
    }

    @PrePersist
    void prePersist() {
        Instant now = Instant.now();
        tenantId = tenant.getId();
        createdAt = now;
        updatedAt = now;
    }
}
