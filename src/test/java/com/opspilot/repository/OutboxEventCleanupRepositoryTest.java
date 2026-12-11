package com.opspilot.repository;

import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.messaging.config.OutboxDestination;
import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.model.OutboxEvent;
import com.opspilot.model.Tenant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@Testcontainers
class OutboxEventCleanupRepositoryTest extends PostgresIntegrationTest {

    private static final Instant CUTOFF = Instant.now().minus(Duration.ofDays(7));

    @Autowired private OutboxEventRepository repository;
    @Autowired private TenantRepository tenantRepository;

    private Tenant tenant;

    @BeforeEach
    void setUp() {
        tenant = tenantRepository.saveAndFlush(new Tenant("Cleanup tenant", "cleanup-" + UUID.randomUUID()));
    }

    @Test
    void deletesOnlyEventsPublishedBeforeCutoff() {
        OutboxEvent oldPublished = event(CUTOFF.minus(Duration.ofDays(1)));
        OutboxEvent recentPublished = event(CUTOFF.plus(Duration.ofHours(1)));
        OutboxEvent pending = event(null);

        int deleted = repository.deletePublishedBefore(CUTOFF, 100);

        assertEquals(1, deleted);
        assertFalse(repository.existsById(oldPublished.getId()));
        assertTrue(repository.existsById(recentPublished.getId()));
        assertTrue(repository.existsById(pending.getId()), "pending events must never be deleted");
    }

    @Test
    void deletesAtMostOneBatchOldestFirst() {
        OutboxEvent oldest = event(CUTOFF.minus(Duration.ofDays(3)));
        OutboxEvent older = event(CUTOFF.minus(Duration.ofDays(2)));
        OutboxEvent old = event(CUTOFF.minus(Duration.ofDays(1)));

        assertEquals(2, repository.deletePublishedBefore(CUTOFF, 2));

        assertFalse(repository.existsById(oldest.getId()));
        assertFalse(repository.existsById(older.getId()));
        assertTrue(repository.existsById(old.getId()));
    }

    private OutboxEvent event(Instant publishedAt) {
        OutboxEvent event = OutboxEvent.ticketCreated(
                new TicketCreatedEvent(UUID.randomUUID(), tenant.getId()), OutboxDestination.RABBITMQ);
        if (publishedAt != null) {
            event.markPublished(publishedAt);
        }
        return repository.saveAndFlush(event);
    }
}
