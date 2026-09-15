package com.opspilot.model;

import com.opspilot.enums.TicketPriority;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Getter
@Entity
@Table(
        name = "sla_policies",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_sla_policies_tenant_id",
                columnNames = {"tenant_id", "id"}
        )
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SlaPolicy implements TenantScoped {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "tenant_id",
            nullable = false,
            updatable = false,
            foreignKey = @ForeignKey(name = "fk_sla_policies_tenant")
    )
    private Tenant tenant;

    @Getter(AccessLevel.NONE)
    @Column(
            name = "tenant_id",
            insertable = false,
            updatable = false
    )
    private UUID tenantId;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false, length = 30)
    private TicketPriority priority;

    @Column(name = "first_response_minutes", nullable = false)
    private Integer firstResponseMinutes;

    @Column(name = "resolution_minutes", nullable = false)
    private Integer resolutionMinutes;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public SlaPolicy(
            Tenant tenant,
            String name,
            TicketPriority priority,
            Integer firstResponseMinutes,
            Integer resolutionMinutes
    ) {
        validateTimes(firstResponseMinutes, resolutionMinutes);
        this.tenant = tenant;
        this.name = name;
        this.priority = priority;
        this.firstResponseMinutes = firstResponseMinutes;
        this.resolutionMinutes = resolutionMinutes;
        this.active = true;
    }

    public void activate() {
        this.active = true;
    }

    public void deactivate() {
        this.active = false;
    }

    private void validateTimes(
            int firstResponseMinutes,
            int resolutionMinutes
    ) {
        if (firstResponseMinutes <= 0) {
            throw new IllegalArgumentException(
                    "First response time must be greater than zero"
            );
        }

        if (resolutionMinutes <= 0) {
            throw new IllegalArgumentException(
                    "Resolution time must be greater than zero"
            );
        }

        if (resolutionMinutes < firstResponseMinutes) {
            throw new IllegalArgumentException(
                    "Resolution time cannot be shorter than first response time"
            );
        }
    }

    @PrePersist
    private void prePersist() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
    }

    @PreUpdate
    private void preUpdate() {
        updatedAt = Instant.now();
    }
}
