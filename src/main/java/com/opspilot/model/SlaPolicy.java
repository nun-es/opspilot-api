package com.opspilot.model;

import com.opspilot.enums.TicketPriority;
import com.opspilot.exception.InvalidSlaPolicyException;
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
import jakarta.persistence.JoinColumns;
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
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uq_sla_policies_tenant_id",
                        columnNames = {"tenant_id", "id"}
                ),
                @UniqueConstraint(
                        name = "uq_sla_policies_tenant_service_priority",
                        columnNames = {"tenant_id", "managed_service_id", "priority"}
                )
        }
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

    @Column(name = "managed_service_id", nullable = false, updatable = false)
    private UUID managedServiceId;

    @Column(name = "calendar_id")
    private UUID calendarId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumns({
            @JoinColumn(name = "calendar_id", referencedColumnName = "id", insertable = false, updatable = false),
            @JoinColumn(name = "tenant_id", referencedColumnName = "tenant_id", insertable = false, updatable = false)
    })
    private BusinessCalendar calendar;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumns(
            value = {
                    @JoinColumn(
                            name = "managed_service_id",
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
            foreignKey = @ForeignKey(name = "fk_sla_policies_managed_service")
    )
    private ManagedService managedService;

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
            ManagedService managedService,
            String name,
            TicketPriority priority,
            Integer firstResponseMinutes,
            Integer resolutionMinutes
    ) {
        validateTimes(firstResponseMinutes, resolutionMinutes);
        validateManagedService(tenant, managedService);
        this.tenant = tenant;
        this.managedService = managedService;
        this.managedServiceId = managedService.getId();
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

    public void useCalendar(BusinessCalendar calendar) {
        validateSameTenant(calendar);
        this.calendar = calendar;
        this.calendarId = calendar == null ? null : calendar.getId();
        this.updatedAt = Instant.now();
    }

    public void update(
            String name,
            TicketPriority priority,
            Integer firstResponseMinutes,
            Integer resolutionMinutes
    ) {
        validateTimes(firstResponseMinutes, resolutionMinutes);
        this.name = name;
        this.priority = priority;
        this.firstResponseMinutes = firstResponseMinutes;
        this.resolutionMinutes = resolutionMinutes;
        this.updatedAt = Instant.now();
    }

    private void validateTimes(
            int firstResponseMinutes,
            int resolutionMinutes
    ) {
        if (firstResponseMinutes <= 0) {
            throw new InvalidSlaPolicyException(
                    "First response time must be greater than zero"
            );
        }

        if (resolutionMinutes <= 0) {
            throw new InvalidSlaPolicyException(
                    "Resolution time must be greater than zero"
            );
        }

        if (resolutionMinutes < firstResponseMinutes) {
            throw new InvalidSlaPolicyException(
                    "Resolution time cannot be shorter than first response time"
            );
        }
    }

    private void validateManagedService(Tenant tenant, ManagedService managedService) {
        if (tenant == null || managedService == null || managedService.getTenant() == null) {
            throw new InvalidSlaPolicyException("Managed service is required");
        }

        Tenant serviceTenant = managedService.getTenant();
        UUID tenantId = tenant.getId();
        UUID serviceTenantId = serviceTenant.getId();
        boolean sameTenant = tenantId != null && serviceTenantId != null
                ? tenantId.equals(serviceTenantId)
                : tenant == serviceTenant;

        if (!sameTenant) {
            throw new InvalidSlaPolicyException(
                    "Managed service must belong to the SLA policy tenant"
            );
        }
    }

    @PrePersist
    private void prePersist() {
        managedServiceId = managedService.getId();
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
