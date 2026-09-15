package com.opspilot.model;

import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketStatus;
import com.opspilot.enums.TicketType;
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
        name = "tickets",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_tickets_tenant_id",
                columnNames = {"tenant_id", "id"}
        )
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Ticket implements TenantScoped {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "tenant_id",
            nullable = false,
            updatable = false,
            foreignKey = @ForeignKey(name = "fk_tickets_tenant")
    )
    private Tenant tenant;

    @Getter(AccessLevel.NONE)
    @Column(
            name = "tenant_id",
            insertable = false,
            updatable = false
    )
    private UUID tenantId;

    @Getter(AccessLevel.NONE)
    @Column(name = "service_id")
    private UUID serviceId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumns(
            value = {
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
            },
            foreignKey = @ForeignKey(name = "fk_tickets_service")
    )
    private ManagedService service;

    @Getter(AccessLevel.NONE)
    @Column(name = "requester_id", nullable = false, updatable = false)
    private UUID requesterId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumns(
            value = {
                    @JoinColumn(
                            name = "requester_id",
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
            foreignKey = @ForeignKey(name = "fk_tickets_requester")
    )
    private User requester;

    @Getter(AccessLevel.NONE)
    @Column(name = "assigned_user_id")
    private UUID assignedUserId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumns(
            value = {
                    @JoinColumn(
                            name = "assigned_user_id",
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
            foreignKey = @ForeignKey(name = "fk_tickets_assigned_user")
    )
    private User assignedUser;

    @Getter(AccessLevel.NONE)
    @Column(name = "assigned_team_id")
    private UUID assignedTeamId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumns(
            value = {
                    @JoinColumn(
                            name = "assigned_team_id",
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
            foreignKey = @ForeignKey(name = "fk_tickets_assigned_team")
    )
    private Team assignedTeam;

    @Getter(AccessLevel.NONE)
    @Column(name = "sla_policy_id")
    private UUID slaPolicyId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumns(
            value = {
                    @JoinColumn(
                            name = "sla_policy_id",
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
            foreignKey = @ForeignKey(name = "fk_tickets_sla_policy")
    )
    private SlaPolicy slaPolicy;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "description", nullable = false)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 30)
    private TicketType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false, length = 30)
    private TicketPriority priority;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private TicketStatus status;

    @Column(name = "first_response_due_at")
    private Instant firstResponseDueAt;

    @Column(name = "resolution_due_at")
    private Instant resolutionDueAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Ticket(
            User requester,
            String title,
            String description,
            TicketType type,
            TicketPriority priority
    ) {
        this.tenant = requester.getTenant();
        this.requester = requester;
        this.requesterId = requester.getId();
        this.title = title;
        this.description = description;
        this.type = type;
        this.priority = priority;
        this.status = TicketStatus.OPEN;
    }

    public void relateTo(ManagedService service) {
        validateSameTenant(service);
        this.service = service;
        this.serviceId = service == null ? null : service.getId();
    }

    public void assignToUser(User user) {
        validateSameTenant(user);
        this.assignedUser = user;
        this.assignedUserId = user == null ? null : user.getId();
    }

    public void assignToTeam(Team team) {
        validateSameTenant(team);
        this.assignedTeam = team;
        this.assignedTeamId = team == null ? null : team.getId();
    }

    public void applySla(SlaPolicy slaPolicy, Instant firstResponseDueAt, Instant resolutionDueAt) {
        validateSameTenant(slaPolicy);
        this.slaPolicy = slaPolicy;
        this.slaPolicyId = slaPolicy == null ? null : slaPolicy.getId();
        this.firstResponseDueAt = firstResponseDueAt;
        this.resolutionDueAt = resolutionDueAt;
    }

    @PrePersist
    private void prePersist() {
        synchronizeRelationIds();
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
        synchronizeRelationIds();
        updatedAt = Instant.now();
    }

    private void synchronizeRelationIds() {
        serviceId = service == null ? null : service.getId();
        requesterId = requester.getId();
        assignedUserId = assignedUser == null ? null : assignedUser.getId();
        assignedTeamId = assignedTeam == null ? null : assignedTeam.getId();
        slaPolicyId = slaPolicy == null ? null : slaPolicy.getId();
    }
}
