package com.opspilot.repository;

import com.opspilot.model.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    @Query(value = """
            SELECT event.*
            FROM outbox_events event
            WHERE event.published_at IS NULL
              AND event.next_attempt_at <= :now
            ORDER BY event.created_at, event.id
            LIMIT :batchSize
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<OutboxEvent> lockPendingForPublication(
            @Param("now") Instant now,
            @Param("batchSize") int batchSize
    );

    /**
     * Deletes up to {@code batchSize} events published before {@code cutoff}.
     * Pending events ({@code published_at IS NULL}) are never deleted.
     * {@code SKIP LOCKED} lets several replicas clean up at the same time.
     */
    @Modifying
    @Query(value = """
            DELETE FROM outbox_events
            WHERE id IN (
                SELECT event.id
                FROM outbox_events event
                WHERE event.published_at < :cutoff
                ORDER BY event.published_at
                LIMIT :batchSize
                FOR UPDATE SKIP LOCKED
            )
            """, nativeQuery = true)
    int deletePublishedBefore(
            @Param("cutoff") Instant cutoff,
            @Param("batchSize") int batchSize
    );
}
