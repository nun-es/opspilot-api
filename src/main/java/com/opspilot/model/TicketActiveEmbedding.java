package com.opspilot.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Array;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Getter
@Entity
@Table(name = "ticket_active_embeddings")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TicketActiveEmbedding {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;
    @Column(name = "ticket_id", nullable = false, updatable = false)
    private UUID ticketId;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumns({
            @JoinColumn(name = "tenant_id", referencedColumnName = "tenant_id", insertable = false, updatable = false),
            @JoinColumn(name = "ticket_id", referencedColumnName = "id", insertable = false, updatable = false)
    })
    private Ticket ticket;
    @Getter(AccessLevel.NONE) @JdbcTypeCode(SqlTypes.VECTOR) @Array(length = 768)
    @Column(name = "embedding", nullable = false, columnDefinition = "vector(768)")
    private float[] embedding;
    @Column(name = "embedding_model", nullable = false, length = 100)
    private String embeddingModel;
    @Column(name = "content_hash", nullable = false, length = 64)
    private String contentHash;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public TicketActiveEmbedding(Ticket ticket, float[] embedding, String model, String hash) {
        this.ticket = Objects.requireNonNull(ticket);
        this.ticketId = ticket.getId();
        this.tenantId = ticket.getTenant().getId();
        update(embedding, model, hash);
    }
    public void update(float[] value, String model, String hash) {
        if (value == null || value.length != 768) throw new IllegalArgumentException("Embedding must contain 768 dimensions");
        boolean nonZero = false;
        for (float item : value) { if (!Float.isFinite(item)) throw new IllegalArgumentException("Invalid embedding value"); nonZero |= item != 0; }
        if (!nonZero) throw new IllegalArgumentException("Embedding must not be zero");
        embedding = value.clone(); embeddingModel = Objects.requireNonNull(model); contentHash = Objects.requireNonNull(hash);
    }
    public float[] getEmbedding() { return embedding.clone(); }
    @PrePersist void create() { createdAt = updatedAt = Instant.now(); }
    @PreUpdate void updateTime() { updatedAt = Instant.now(); }
}
