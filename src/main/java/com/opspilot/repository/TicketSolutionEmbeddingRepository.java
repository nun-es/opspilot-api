package com.opspilot.repository;

import com.opspilot.model.TicketSolutionEmbedding;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TicketSolutionEmbeddingRepository extends JpaRepository<TicketSolutionEmbedding, UUID> {

    Optional<TicketSolutionEmbedding> findByTenantIdAndTicketId(
            UUID tenantId,
            UUID ticketId
    );

    @Query(value = """
            SELECT
                t.id AS "ticketId",
                t.title AS "title",
                t.description AS "description",
                t.resolution_description AS "resolutionDescription",
                1 - (e.embedding <=> CAST(:embedding AS vector)) AS "similarity"
            FROM ticket_solution_embeddings e
            JOIN tickets t
                ON t.id = e.ticket_id
                AND t.tenant_id = e.tenant_id
            WHERE e.tenant_id = :tenantId
                AND e.embedding_model = :model
                AND t.status IN ('RESOLVED', 'CLOSED')
                AND (1 - (e.embedding <=> CAST(:embedding AS vector))) >= :minSimilarity
            ORDER BY e.embedding <=> CAST(:embedding AS vector)
            LIMIT :limit
            """, nativeQuery = true)
    List<SimilarTicketProjection> findSimilarTickets(
            @Param("tenantId") UUID tenantId,
            @Param("embedding") String embedding,
            @Param("model") String model,
            @Param("minSimilarity") double minSimilarity,
            @Param("limit") int limit
    );
}
