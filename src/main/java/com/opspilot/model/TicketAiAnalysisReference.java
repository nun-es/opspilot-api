package com.opspilot.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Objects;
import java.util.UUID;

@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@EqualsAndHashCode
public class TicketAiAnalysisReference {

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "referenced_ticket_id", nullable = false)
    private UUID referencedTicketId;

    public TicketAiAnalysisReference(
            UUID tenantId,
            UUID referencedTicketId
    ) {
        this.tenantId = Objects.requireNonNull(tenantId);
        this.referencedTicketId =
                Objects.requireNonNull(referencedTicketId);
    }
}