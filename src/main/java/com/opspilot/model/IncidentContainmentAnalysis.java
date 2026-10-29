package com.opspilot.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.Instant;
import java.util.UUID;

@Entity @Getter @Table(name = "incident_containment_analyses")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IncidentContainmentAnalysis {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "incident_id", nullable = false) private UUID incidentId;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(name = "context_hash", nullable = false, length = 64) private String contextHash;
    @Column(name = "result_json", nullable = false, columnDefinition = "TEXT") private String resultJson;
    @Column(name = "generated_at", nullable = false) private Instant generatedAt;

    public IncidentContainmentAnalysis(UUID tenantId, UUID incidentId, UUID userId,
                                       String contextHash, String resultJson, Instant generatedAt) {
        this.tenantId = tenantId; this.incidentId = incidentId; this.userId = userId;
        update(contextHash, resultJson, generatedAt);
    }
    public void update(String contextHash, String resultJson, Instant generatedAt) {
        this.contextHash = contextHash; this.resultJson = resultJson; this.generatedAt = generatedAt;
    }
}
