package com.opspilot.repository;

import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketSolutionEmbedding;
import com.opspilot.model.User;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@Testcontainers
class TicketSolutionEmbeddingRepositoryTest extends PostgresIntegrationTest {
    @Autowired
    TenantRepository tenants;
    @Autowired
    UserRepository users;
    @Autowired
    TicketRepository tickets;
    @Autowired
    TicketSolutionEmbeddingRepository embeddings;
    @Autowired
    EntityManager entityManager;

    @Test
    void cosineQueryOrdersLimitsAndIsolatesTenantAndStatus() {
        Tenant own = tenants.saveAndFlush(new Tenant("RAG tenant", "rag-query-own"));
        Tenant other = tenants.saveAndFlush(new Tenant("Other tenant", "rag-query-other"));
        User requester = users.saveAndFlush(new User(own, "Requester", "rag-own@example.com", "hash", UserStatus.ACTIVE));
        User otherRequester = users.saveAndFlush(new User(other, "Requester", "rag-other@example.com", "hash", UserStatus.ACTIVE));

        Ticket best = indexed(requester, "best", 1.0f, 0.0f, true);
        Ticket second = indexed(requester, "second", 0.8f, 0.6f, true);
        Ticket closed = indexed(requester, "closed", 0.9f, 0.4f, true);
        closed.close();
        tickets.saveAndFlush(closed);
        for (int i = 0; i < 5; i++) {
            indexed(requester, "extra-" + i, 0.77f, 0.63f, true);
        }
        indexed(requester, "below-threshold", 0.0f, 1.0f, true);
        indexed(requester, "unresolved", 1.0f, 0.0f, false);
        indexed(otherRequester, "other-tenant", 1.0f, 0.0f, true);
        entityManager.flush();
        entityManager.clear();

        TicketSolutionEmbedding persisted = embeddings.findByTenantIdAndTicketId(
                own.getId(), best.getId()).orElseThrow();
        assertEquals(768, persisted.getEmbedding().length);
        assertEquals(1.0f, persisted.getEmbedding()[0]);
        assertEquals(own.getId(), persisted.getTenantId());

        List<SimilarTicketProjection> found = embeddings.findSimilarTickets(
                own.getId(), vector(1.0f, 0.0f), "nomic-embed-text", 0.75, 5);

        assertEquals(5, found.size());
        assertEquals(best.getId(), found.getFirst().getTicketId());
        assertEquals(1.0, found.getFirst().getSimilarity(), 0.00001);
        assertTrue(found.stream().anyMatch(result -> result.getTicketId().equals(second.getId())));
        assertTrue(found.stream().anyMatch(result -> result.getTicketId().equals(closed.getId())));
        assertTrue(found.stream().allMatch(result -> result.getSimilarity() >= 0.75));
        for (int i = 1; i < found.size(); i++) {
            assertTrue(found.get(i - 1).getSimilarity() >= found.get(i).getSimilarity());
        }
        assertTrue(embeddings.findSimilarTickets(
                own.getId(), vector(0.0f, -1.0f), "nomic-embed-text", 0.75, 5).isEmpty());
    }

    private Ticket indexed(User requester, String title, float x, float y, boolean resolved) {
        Ticket ticket = new Ticket(requester, title, "Description of " + title,
                TicketType.INCIDENT, TicketPriority.HIGH);
        if (resolved) ticket.resolve("Resolution of " + title);
        ticket = tickets.saveAndFlush(ticket);
        float[] value = new float[768];
        value[0] = x;
        value[1] = y;
        embeddings.saveAndFlush(new TicketSolutionEmbedding(ticket, value, "nomic-embed-text", "hash-" + title));
        return ticket;
    }

    private String vector(float x, float y) {
        float[] values = new float[768];
        values[0] = x;
        values[1] = y;
        StringBuilder result = new StringBuilder("[");
        for (int i = 0; i < values.length; i++) {
            if (i > 0) result.append(',');
            result.append(values[i]);
        }
        return result.append(']').toString();
    }
}
