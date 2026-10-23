package com.opspilot.repository;

import com.opspilot.model.TicketActiveEmbedding;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TicketActiveEmbeddingRepository extends JpaRepository<TicketActiveEmbedding, UUID> {
    Optional<TicketActiveEmbedding> findByTenantIdAndTicketId(UUID tenantId, UUID ticketId);

    @Query(value = """
        SELECT t.id AS "ticketId", t.service_id AS "serviceId", t.title AS "title",
               1 - (e.embedding <=> CAST(:embedding AS vector)) AS "similarity", t.created_at AS "createdAt"
        FROM ticket_active_embeddings e
        JOIN tickets t ON t.id=e.ticket_id AND t.tenant_id=e.tenant_id
        WHERE e.tenant_id=:tenantId AND e.embedding_model=:model AND t.id<>:ticketId
          AND t.status IN ('OPEN','ASSIGNED','IN_PROGRESS','WAITING_FOR_CUSTOMER')
          AND t.created_at >= :since
          AND (1 - (e.embedding <=> CAST(:embedding AS vector))) >= :minSimilarity
        ORDER BY e.embedding <=> CAST(:embedding AS vector), t.created_at DESC
        LIMIT :limit
        """, nativeQuery = true)
    List<ActiveSimilarTicketProjection> findSimilarActive(@Param("tenantId") UUID tenantId,
            @Param("ticketId") UUID ticketId, @Param("embedding") String embedding,
            @Param("model") String model, @Param("since") Instant since,
            @Param("minSimilarity") double minSimilarity, @Param("limit") int limit);
}
