package com.opspilot.model;

import com.opspilot.enums.AiAnalysisStatus;
import com.opspilot.enums.AiReviewStatus;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Getter
@Entity
@Table(
        name = "ticket_ai_analyses",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_ticket_ai_analyses_ticket",
                columnNames = {"tenant_id", "ticket_id"}
        ),
        indexes = {
                @Index(
                        name = "idx_ticket_ai_analyses_tenant_id",
                        columnList = "tenant_id"
                ),
                @Index(
                        name = "idx_ticket_ai_analyses_status",
                        columnList = "tenant_id,status"
                )
        }
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TicketAiAnalysis implements TenantScoped {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "tenant_id",
            nullable = false,
            updatable = false,
            foreignKey = @ForeignKey(
                    name = "fk_ticket_ai_analyses_tenant"
            )
    )
    private Tenant tenant;

    @Getter(AccessLevel.NONE)
    @Column(
            name = "tenant_id",
            insertable = false,
            updatable = false
    )
    private UUID tenantId;

    @Column(
            name = "ticket_id",
            nullable = false,
            updatable = false
    )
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
            foreignKey = @ForeignKey(
                    name = "fk_ticket_ai_analyses_ticket"
            )
    )
    private Ticket ticket;

    @Enumerated(EnumType.STRING)
    @Column(name = "suggested_priority", length = 30)
    private TicketPriority suggestedPriority;

    @Enumerated(EnumType.STRING)
    @Column(name = "suggested_type", length = 30)
    private TicketType suggestedType;

    @Column(name = "suggested_team_id")
    private UUID suggestedTeamId;

    @Column(name = "summary", columnDefinition = "TEXT")
    private String summary;

    @Column(name = "reason", columnDefinition = "TEXT")
    private String reason;

    // Nova funcionalidade: ações sugeridas pela IA
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "suggested_actions", columnDefinition = "jsonb")
    private List<String> suggestedActions;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private AiAnalysisStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "review_status", nullable = false, length = 30)
    private AiReviewStatus reviewStatus = AiReviewStatus.PENDING;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(
            name = "ticket_ai_analysis_references",
            joinColumns = @JoinColumn(
                    name = "analysis_id",
                    referencedColumnName = "id"
            )
    )
    private Set<TicketAiAnalysisReference> references =
            new HashSet<>();

    @Column(name = "model_name", nullable = false, length = 100)
    private String modelName;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "last_failure", columnDefinition = "TEXT")
    private String lastFailure;

    @Column(name = "failure_type", length = 20)
    private String failureType;

    @Column(name = "last_failed_at")
    private Instant lastFailedAt;

    @Column(name = "retry_requested_at")
    private Instant retryRequestedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public TicketAiAnalysis(
            Ticket ticket,
            String modelName
    ) {
        this.tenant = ticket.getTenant();
        this.ticket = ticket;
        this.ticketId = ticket.getId();
        this.modelName = modelName;
        this.status = AiAnalysisStatus.PENDING;
    }

    public void complete(
            TicketPriority suggestedPriority,
            TicketType suggestedType,
            UUID suggestedTeamId,
            String summary,
            String reason,
            List<String> suggestedActions
    ) {
        this.suggestedPriority = suggestedPriority;
        this.suggestedType = suggestedType;
        this.suggestedTeamId = suggestedTeamId;
        this.summary = summary;
        this.reason = reason;
        this.suggestedActions = List.copyOf(suggestedActions);
        this.status = AiAnalysisStatus.COMPLETED;
    }

    public void fail() { fail("Analysis failed", "TRANSIENT"); }

    public void fail(String message, String type) {
        this.status = AiAnalysisStatus.FAILED;
        this.lastFailure = message == null ? "Analysis failed" : message.substring(0, Math.min(message.length(), 2000));
        this.failureType = type;
        this.lastFailedAt = Instant.now();
    }

    public void accept() {
        this.reviewStatus = AiReviewStatus.ACCEPTED;
    }

    public void reject() {
        this.reviewStatus = AiReviewStatus.REJECTED;
    }

    public void setReferencedTickets(List<UUID> ticketIds) {
        Objects.requireNonNull(ticketIds);

        UUID currentTenantId = Objects.requireNonNull(
                tenant.getId()
        );

        references.clear();

        for (UUID ticketId : ticketIds) {
            references.add(
                    new TicketAiAnalysisReference(
                            currentTenantId,
                            ticketId
                    )
            );
        }
    }

    @Transient
    public Set<UUID> getReferencedTicketIds() {
        return references.stream()
                .map(TicketAiAnalysisReference::getReferencedTicketId)
                .collect(Collectors.toSet());
    }

    public void retry(String modelName) {
        this.modelName = modelName;
        this.suggestedPriority = null;
        this.suggestedType = null;
        this.suggestedTeamId = null;
        this.summary = null;
        this.reason = null;
        this.suggestedActions = null;
        this.status = AiAnalysisStatus.PENDING;
        this.reviewStatus = AiReviewStatus.PENDING;
        this.retryRequestedAt = Instant.now();
    }

    public void startProcessing() {
        if (status != AiAnalysisStatus.PENDING) throw new IllegalStateException("AI analysis is not pending");
        status = AiAnalysisStatus.PROCESSING;
        attemptCount++;
    }

    public boolean canRetry(int maxAttempts) {
        return status == AiAnalysisStatus.FAILED && reviewStatus == AiReviewStatus.PENDING
                && attemptCount < maxAttempts && !"PERMANENT".equals(failureType);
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

        this.ticketId = ticket.getId();
    }

    @PreUpdate
    private void preUpdate() {
        this.updatedAt = Instant.now();
    }
}
