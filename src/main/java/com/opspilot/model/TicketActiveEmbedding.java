package com.opspilot.model;

import com.opspilot.util.EmbeddingVectors;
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

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "ticket_id", nullable = false, updatable = false)
    private UUID ticketId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumns({
            @JoinColumn(
                    name = "tenant_id",
                    referencedColumnName = "tenant_id",
                    insertable = false,
                    updatable = false
            ),
            @JoinColumn(
                    name = "ticket_id",
                    referencedColumnName = "id",
                    insertable = false,
                    updatable = false
            )
    })
    private Ticket ticket;

    @Getter(AccessLevel.NONE)
    @JdbcTypeCode(SqlTypes.VECTOR)
    @Array(length = EmbeddingVectors.DIMENSIONS)
    @Column(
            name = "embedding",
            nullable = false,
            columnDefinition = "vector(" + EmbeddingVectors.DIMENSIONS + ")"
    )
    private float[] embedding;

    @Column(name = "embedding_model", nullable = false, length = 100)
    private String embeddingModel;

    @Column(name = "content_hash", nullable = false, length = 64)
    private String contentHash;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public TicketActiveEmbedding(
            Ticket ticket,
            float[] embedding,
            String embeddingModel,
            String contentHash
    ) {
        this.ticket = Objects.requireNonNull(ticket);
        this.ticketId = ticket.getId();
        this.tenantId = ticket.getTenant().getId();

        update(embedding, embeddingModel, contentHash);
    }

    public void update(
            float[] embedding,
            String embeddingModel,
            String contentHash
    ) {
        EmbeddingVectors.requireValid(embedding);

        this.embedding = embedding.clone();
        this.embeddingModel = Objects.requireNonNull(embeddingModel);
        this.contentHash = Objects.requireNonNull(contentHash);
    }

    public float[] getEmbedding() {
        return embedding.clone();
    }

    @PrePersist
    void prePersist() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = Instant.now();
    }
}
