package com.opspilot.model;

import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketStatus;
import com.opspilot.enums.TicketType;
import com.opspilot.exception.InvalidTicketStateException;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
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

    @Column(name = "first_response_warning_at")
    private Instant firstResponseWarningAt;

    @Column(name = "first_response_at")
    private Instant firstResponseAt;

    @Column(name = "resolution_due_at")
    private Instant resolutionDueAt;

    @Column(name = "resolution_warning_at")
    private Instant resolutionWarningAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "resolution_description", columnDefinition = "TEXT")
    private String resolutionDescription;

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

    public void assertEditable() {
        if (status == TicketStatus.RESOLVED
                || status == TicketStatus.CLOSED
                || status == TicketStatus.CANCELLED) {

            throw new InvalidTicketStateException(
                    "Ticket must be active to be modified"
            );
        }
    }

    public void relateTo(ManagedService service) {
        assertEditable();
        validateSameTenant(service);
        this.service = service;
        this.serviceId = service == null ? null : service.getId();
        touch();
    }

    public void updateDetails(String title, String description, TicketType type) {
        assertEditable();

        this.title = title;
        this.description = description;
        this.type = type;
        touch();
    }

    public void assignTo(User user) {
        assignToUser(user);
    }

    public void assignTo(Team team) {
        assertEditable();
        assignToTeam(team);
    }

    public void assignToUser(User user) {
        assertEditable();
        validateSameTenant(user);
        this.assignedUser = user;
        this.assignedUserId = user == null ? null : user.getId();
        touch();
    }

    public void assignToTeam(Team team) {
        assertEditable();
        validateSameTenant(team);
        this.assignedTeam = team;
        this.assignedTeamId = team == null ? null : team.getId();
        touch();
    }

    public void applySla(SlaPolicy slaPolicy) {
        assertEditable();
        validateSameTenant(slaPolicy);
        this.slaPolicy = slaPolicy;
        this.slaPolicyId = slaPolicy == null ? null : slaPolicy.getId();

        if (slaPolicy == null) {
            this.firstResponseDueAt = null;
            this.firstResponseWarningAt = null;
            this.resolutionDueAt = null;
            this.resolutionWarningAt = null;
            touch();
            return;
        }

        Instant slaStartedAt = Instant.now();
        BusinessCalendar calendar = slaPolicy.getCalendar();
        com.opspilot.service.BusinessTimeCalculator calculator = new com.opspilot.service.BusinessTimeCalculator();
        if (firstResponseAt == null) {
            this.firstResponseDueAt = calculator.addMinutes(slaStartedAt, slaPolicy.getFirstResponseMinutes(), calendar);
            this.firstResponseWarningAt = calculator.addMinutes(slaStartedAt, Math.max(1, slaPolicy.getFirstResponseMinutes() * 4L / 5L), calendar);
        }
        this.resolutionDueAt = calculator.addMinutes(slaStartedAt, slaPolicy.getResolutionMinutes(), calendar);
        this.resolutionWarningAt = calculator.addMinutes(slaStartedAt, Math.max(1, slaPolicy.getResolutionMinutes() * 4L / 5L), calendar);
        touch();
    }

    private Instant warningAt(Instant startedAt, int durationMinutes) {
        Duration duration = Duration.ofMinutes(durationMinutes);
        return startedAt.plus(duration.multipliedBy(4).dividedBy(5));
    }

    public void changePriority(TicketPriority priority) {
        assertEditable();
        this.priority = priority;
        touch();
    }

    public void changeType(TicketType type) {
        assertEditable();
        this.type = Objects.requireNonNull(type);
        touch();
    }

    public void markAssigned() {
        assertEditable();
        transitionTo(TicketStatus.ASSIGNED);
    }

    public void startProgress() {
        assertEditable();
        transitionTo(TicketStatus.IN_PROGRESS);
    }

    public void waitForCustomer() {
        assertEditable();
        transitionTo(TicketStatus.WAITING_FOR_CUSTOMER);
    }

    public void resolve(String resolutionDescription) {
        assertEditable();

        if (resolutionDescription == null || resolutionDescription.isBlank()) {
            throw new IllegalArgumentException(
                    "Resolution description cannot be empty"
            );
        }

        this.resolutionDescription = resolutionDescription.trim();
        this.resolvedAt = Instant.now();
        this.closedAt = null;
        this.status = TicketStatus.RESOLVED;
        touch();
    }

    public void close() {
        if (status == TicketStatus.CLOSED
                || status == TicketStatus.CANCELLED) {
            throw new InvalidTicketStateException(
                    "Ticket cannot be closed from its current status"
            );
        }

        closedAt = Instant.now();
        status = TicketStatus.CLOSED;
        touch();
    }

    public void cancel() {
        assertEditable();
        transitionTo(TicketStatus.CANCELLED);
    }

    public void reopen() {
        if (status == TicketStatus.CLOSED
                || status == TicketStatus.CANCELLED) {
            throw new InvalidTicketStateException(
                    "Closed or cancelled tickets cannot be reopened"
            );
        }
        status = TicketStatus.OPEN;
        resolvedAt = null;
        closedAt = null;
        resolutionDescription = null;
        touch();
    }

    public void markFirstResponse() {
        assertEditable();
        if (firstResponseAt == null) {
            firstResponseAt = Instant.now();
            touch();
        }
    }

    private void transitionTo(TicketStatus newStatus) {
        assertEditable();
        status = newStatus;
        resolvedAt = null;
        closedAt = null;
        resolutionDescription = null;
        touch();
    }

    private void touch() {
        if (id != null) {
            updatedAt = Instant.now();
        }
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
