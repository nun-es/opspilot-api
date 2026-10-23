package com.opspilot.model;

import com.opspilot.enums.IncidentAssociationSource;
import com.opspilot.exception.TenantMismatchException;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Getter @Entity @Table(name = "incident_tickets")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IncidentTicket {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(name = "tenant_id", nullable = false, updatable = false) private UUID tenantId;
    @Column(name = "incident_id", nullable = false, updatable = false) private UUID incidentId;
    @Column(name = "ticket_id", nullable = false, updatable = false) private UUID ticketId;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumns({@JoinColumn(name="tenant_id", referencedColumnName="tenant_id", insertable=false, updatable=false), @JoinColumn(name="incident_id", referencedColumnName="id", insertable=false, updatable=false)})
    private Incident incident;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumns({@JoinColumn(name="tenant_id", referencedColumnName="tenant_id", insertable=false, updatable=false), @JoinColumn(name="ticket_id", referencedColumnName="id", insertable=false, updatable=false)})
    private Ticket ticket;
    @Enumerated(EnumType.STRING) @Column(name="association_source", nullable=false, length=20) private IncidentAssociationSource associationSource;
    @Column(name="similarity_score") private Double similarityScore;
    @Column(name="associated_at", nullable=false, updatable=false) private Instant associatedAt;

    public IncidentTicket(Incident incident, Ticket ticket, IncidentAssociationSource source, Double score) {
        this.incident = Objects.requireNonNull(incident); this.ticket = Objects.requireNonNull(ticket);
        if (!incident.getTenant().getId().equals(ticket.getTenant().getId())) throw new TenantMismatchException();
        tenantId = incident.getTenant().getId(); incidentId = incident.getId(); ticketId = ticket.getId(); associationSource = source;
        if (score != null && (score < 0 || score > 1)) throw new IllegalArgumentException("Similarity score must be between 0 and 1");
        similarityScore = score;
    }
    @PrePersist void create() { tenantId=incident.getTenant().getId(); incidentId=incident.getId(); ticketId=ticket.getId(); associatedAt=Instant.now(); }
}
