package com.opspilot.model;

import com.opspilot.enums.ServiceStatus;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Getter
@Entity
@Table(
        name = "services",
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_services_tenant_name", columnNames = {"tenant_id", "name"}),
                @UniqueConstraint(name = "uq_services_tenant_id", columnNames = {"tenant_id", "id"})
        }
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ManagedService implements TenantScoped {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "tenant_id",
            nullable = false,
            updatable = false,
            foreignKey = @ForeignKey(name = "fk_services_tenant")
    )
    private Tenant tenant;

    @Getter(AccessLevel.NONE)
    @Column(
            name = "tenant_id",
            insertable = false,
            updatable = false
    )
    private UUID tenantId;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "description", length = 500)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private ServiceStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public ManagedService(Tenant tenant, String name, String description) {
        this.tenant = tenant;
        this.name = name;
        this.description = description;
        this.status = ServiceStatus.ACTIVE;
    }

    public void update(String name, String description) {
        this.name = name;
        this.description = description;
        this.updatedAt = Instant.now();
    }

    public void rename(String name) {
        this.name = name;
    }

    public void updateDescription(String description) {
        this.description = description;
    }

    public void activate() {
        updateStatus(ServiceStatus.ACTIVE);
    }

    public void deactivate() {
        updateStatus(ServiceStatus.INACTIVE);
    }

    public void putInMaintenance() {
        updateStatus(ServiceStatus.MAINTENANCE);
    }

    public void updateStatus(ServiceStatus status) {
        this.status = status;
        this.updatedAt = Instant.now();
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
