package com.opspilot.repository;

import com.opspilot.model.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;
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
}
