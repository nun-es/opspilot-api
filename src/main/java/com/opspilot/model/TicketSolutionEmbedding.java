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
@Table(
        name = "ticket_solution_embeddings",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_ticket_solution_embeddings_ticket",
                columnNames = {"tenant_id", "ticket_id"}
        )
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TicketSolutionEmbedding {

    private static final int EMBEDDING_DIMENSIONS = 768;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "ticket_id", nullable = false, updatable = false)
    private UUID ticketId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumns(
            value = {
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
            },
            foreignKey = @ForeignKey(
                    name = "fk_ticket_solution_embeddings_ticket"
            )
    )
    private Ticket ticket;

    @Getter(AccessLevel.NONE)
    @JdbcTypeCode(SqlTypes.VECTOR)
    @Array(length = EMBEDDING_DIMENSIONS)
    @Column(
            name = "embedding",
            nullable = false,
            columnDefinition = "vector(768)"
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

    public TicketSolutionEmbedding(
            Ticket ticket,
            float[] embedding,
            String embeddingModel,
            String contentHash
    ) {
        this.ticket = Objects.requireNonNull(ticket);
        this.ticketId = Objects.requireNonNull(ticket.getId());
        this.tenantId = ticket.getTenant().getId();

        updateEmbedding(embedding, embeddingModel, contentHash);
    }

    public float[] getEmbedding() {
        return embedding.clone();
    }

    public void updateEmbedding(
            float[] embedding,
            String embeddingModel,
            String contentHash
    ) {
        Objects.requireNonNull(embedding);

        if (embedding.length != EMBEDDING_DIMENSIONS) {
            throw new IllegalArgumentException(
                    "Embedding must contain 768 dimensions"
            );
        }

        boolean nonZero = false;
        for (float value : embedding) {
            if (!Float.isFinite(value)) {
                throw new IllegalArgumentException(
                        "Embedding contains an invalid number"
                );
            }
            nonZero |= value != 0.0f;
        }
        if (!nonZero) {
            throw new IllegalArgumentException("Embedding must not be zero");
        }

        this.embedding = embedding.clone();
        this.embeddingModel = Objects.requireNonNull(embeddingModel);
        this.contentHash = Objects.requireNonNull(contentHash);
    }

    @PrePersist
    private void prePersist() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    private void preUpdate() {
        updatedAt = Instant.now();
    }
}