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
@Table(name = "incidents", uniqueConstraints = @UniqueConstraint(name = "uq_incidents_tenant_id", columnNames = {"tenant_id", "id"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Incident implements TenantScoped {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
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
            @JoinColumn(name = "service_id", referencedColumnName = "id", insertable = false, updatable = false),
            @JoinColumn(name = "tenant_id", referencedColumnName = "tenant_id", insertable = false, updatable = false)
    })
    private ManagedService service;
    @Column(nullable = false, length = 200) private String title;
    @Column(nullable = false, columnDefinition = "TEXT") private String description;
    @Column(name = "correlation_explanation", columnDefinition = "TEXT") private String correlationExplanation;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) private IncidentStatus status;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) private IncidentSeverity severity;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;
    @Column(name = "confirmed_at") private Instant confirmedAt;
    @Column(name = "resolved_at") private Instant resolvedAt;
    @Column(name = "confirmed_by") private UUID confirmedById;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumns({
            @JoinColumn(name = "confirmed_by", referencedColumnName = "id", insertable = false, updatable = false),
            @JoinColumn(name = "tenant_id", referencedColumnName = "tenant_id", insertable = false, updatable = false)
    })
    private User confirmedBy;
    @Version private long version;
    @Column(name="escalation_policy_id") private UUID escalationPolicyId;
    @ManyToOne(fetch=FetchType.LAZY) @JoinColumns({@JoinColumn(name="escalation_policy_id",referencedColumnName="id",insertable=false,updatable=false),@JoinColumn(name="tenant_id",referencedColumnName="tenant_id",insertable=false,updatable=false)}) private IncidentEscalationPolicy escalationPolicy;
    @Column(name="assigned_user_id") private UUID assignedUserId;
    @Column(name="assigned_team_id") private UUID assignedTeamId;
    @Column(name="acknowledged_at") private Instant acknowledgedAt;
    @Column(name="acknowledged_by") private UUID acknowledgedById;
    @Column(name="current_escalation_level",nullable=false) private int currentEscalationLevel;
    @Column(name="next_escalation_at") private Instant nextEscalationAt;

    public Incident(Tenant tenant, ManagedService service, String title, String description, String explanation) {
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
        require(IncidentStatus.SUGGESTED);
        validateSameTenant(actor); status = IncidentStatus.CONFIRMED; confirmedAt = Instant.now(); confirmedBy = actor; confirmedById = actor.getId(); touch();
    }
    public void reject() { require(IncidentStatus.SUGGESTED); status = IncidentStatus.REJECTED; touch(); }
    public void changeSeverity(IncidentSeverity value) { severity = Objects.requireNonNull(value); touch(); }
    public void transitionTo(IncidentStatus target) {
        if (target == status) return;
        boolean valid = switch (status) {
            case SUGGESTED -> false; // Confirmation and rejection require their audited commands.
            case CONFIRMED -> target == IncidentStatus.INVESTIGATING || target == IncidentStatus.RESOLVED;
            case INVESTIGATING -> target == IncidentStatus.RESOLVED || target == IncidentStatus.CONFIRMED;
            case RESOLVED -> target == IncidentStatus.INVESTIGATING;
            case REJECTED -> false;
        };
        if (!valid) throw new InvalidIncidentStateException("Invalid incident transition from " + status + " to " + target);
        status = target; resolvedAt = target == IncidentStatus.RESOLVED ? Instant.now() : null; touch();
    }
    public void refreshSuggestion(String newDescription, String explanation) {
        if (status == IncidentStatus.SUGGESTED) { description = newDescription; correlationExplanation = explanation; touch(); }
    }
    public void beginEscalation(IncidentEscalationPolicy policy,Instant next){validateSameTenant(policy);escalationPolicy=policy;escalationPolicyId=policy.getId();currentEscalationLevel=0;nextEscalationAt=next;touch();}
    public void acknowledge(User actor){validateSameTenant(actor);if(status!=IncidentStatus.CONFIRMED&&status!=IncidentStatus.INVESTIGATING)throw new InvalidIncidentStateException("Only active incidents can be acknowledged");acknowledgedAt=Instant.now();acknowledgedById=actor.getId();if(escalationPolicy!=null&&escalationPolicy.isStopOnAcknowledge())nextEscalationAt=null;touch();}
    public void advanceEscalation(int level,Instant next,UUID userId,UUID teamId){if(level<=currentEscalationLevel)throw new IllegalStateException("Escalation level already executed");currentEscalationLevel=level;nextEscalationAt=next;if(userId!=null)assignedUserId=userId;if(teamId!=null)assignedTeamId=teamId;touch();}
    public void stopEscalation(){nextEscalationAt=null;touch();}
    private void require(IncidentStatus expected) { if (status != expected) throw new InvalidIncidentStateException("Incident must be " + expected); }
    private void touch() { updatedAt = Instant.now(); }
    @PrePersist void create() { tenantId = tenant.getId(); createdAt = updatedAt = Instant.now(); }
}
