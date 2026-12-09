package com.opspilot.service;

import com.opspilot.ai.OllamaEmbeddingProvider;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.User;
import com.opspilot.repository.TenantRepository;
import com.opspilot.repository.TicketRepository;
import com.opspilot.repository.TicketSolutionEmbeddingRepository;
import com.opspilot.repository.UserRepository;
import jakarta.persistence.EntityManager;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@DataJpaTest
@Testcontainers
@Import(TicketSolutionEmbeddingService.class)
class TicketSolutionEmbeddingServiceIntegrationTest extends PostgresIntegrationTest {

    @Autowired TenantRepository tenants;
    @Autowired UserRepository users;
    @Autowired TicketRepository tickets;
    @Autowired TicketSolutionEmbeddingRepository embeddings;
    @Autowired TicketSolutionEmbeddingService service;
    @Autowired EntityManager entityManager;
    @Autowired DataSource dataSource;
    @MockitoBean OllamaEmbeddingProvider provider;

    @Test
    void duplicateDeliveryKeepsOneEmbeddingAndAvoidsSecondOllamaCall() {
        Tenant tenant = tenants.saveAndFlush(new Tenant("Embedding tenant", "embedding-retry-tenant"));
        User requester = users.saveAndFlush(new User(tenant, "Requester",
                "embedding-retry@example.com", "hash", UserStatus.ACTIVE));
        Ticket ticket = new Ticket(requester, "Incident", "Description",
                TicketType.INCIDENT, TicketPriority.HIGH);
        ticket.resolve("Restarted worker");
        Ticket saved = tickets.saveAndFlush(ticket);
        Double[] values = new Double[768];
        Arrays.fill(values, 0.0);
        values[0] = 1.0;
        when(provider.modelName()).thenReturn("nomic-embed-text");
        when(provider.generateEmbedding(anyString())).thenReturn(List.of(values));

        service.indexTicket(tenant.getId(), saved.getId());
        entityManager.flush();
        entityManager.clear();
        service.indexTicket(tenant.getId(), saved.getId());
        entityManager.flush();

        assertEquals(1, embeddings.findAll().stream()
                .filter(embedding -> embedding.getTicketId().equals(saved.getId()))
                .count());
        assertEquals(tenant.getId(), embeddings.findByTenantIdAndTicketId(
                tenant.getId(), saved.getId()).orElseThrow().getTenantId());
        verify(provider, times(1)).generateEmbedding(anyString());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentDeliveriesKeepOneEmbedding() throws Exception {
        Tenant tenant = tenants.saveAndFlush(new Tenant("Concurrent tenant", "embedding-concurrent-tenant"));
        User requester = users.saveAndFlush(new User(tenant, "Requester",
                "embedding-concurrent@example.com", "hash", UserStatus.ACTIVE));
        Ticket ticket = new Ticket(requester, "Concurrent incident", "Description",
                TicketType.INCIDENT, TicketPriority.HIGH);
        ticket.resolve("Restarted worker");
        Ticket saved = tickets.saveAndFlush(ticket);
        Double[] values = new Double[768];
        Arrays.fill(values, 0.0);
        values[0] = 1.0;
        CountDownLatch firstEmbeddingStarted = new CountDownLatch(1);
        CountDownLatch finishFirstEmbedding = new CountDownLatch(1);
        when(provider.modelName()).thenReturn("nomic-embed-text");
        when(provider.generateEmbedding(anyString())).thenAnswer(invocation -> {
            firstEmbeddingStarted.countDown();
            assertEquals(true, finishFirstEmbedding.await(10, TimeUnit.SECONDS));
            return List.of(values);
        });

        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> service.indexTicket(tenant.getId(), saved.getId()));
            assertEquals(true, firstEmbeddingStarted.await(10, TimeUnit.SECONDS));
            var second = executor.submit(() -> service.indexTicket(tenant.getId(), saved.getId()));
            finishFirstEmbedding.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        } finally {
            finishFirstEmbedding.countDown();
            executor.shutdownNow();
        }

        // The ticket is no longer locked while Ollama runs, so both deliveries may
        // generate the vector. The short locked write still keeps a single row.
        assertEquals(1, embeddings.findAll().stream()
                .filter(embedding -> embedding.getTicketId().equals(saved.getId()))
                .count());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void ticketRowIsNotLockedAndNoTransactionIsOpenWhileOllamaRuns() {
        Tenant tenant = tenants.saveAndFlush(new Tenant("Unlocked tenant", "embedding-unlocked-tenant"));
        User requester = users.saveAndFlush(new User(tenant, "Requester",
                "embedding-unlocked@example.com", "hash", UserStatus.ACTIVE));
        Ticket ticket = new Ticket(requester, "Unlocked incident", "Description",
                TicketType.INCIDENT, TicketPriority.HIGH);
        ticket.resolve("Restarted worker");
        Ticket saved = tickets.saveAndFlush(ticket);
        Double[] values = new Double[768];
        Arrays.fill(values, 0.0);
        values[0] = 1.0;
        when(provider.modelName()).thenReturn("nomic-embed-text");
        when(provider.generateEmbedding(anyString())).thenAnswer(invocation -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive(),
                    "Ollama must be called outside a transaction");
            // Another connection must be able to lock the ticket immediately,
            // e.g. a user editing it while the embedding is generated.
            try (var connection = dataSource.getConnection();
                 var lock = connection.prepareStatement(
                         "SELECT id FROM tickets WHERE id = ? FOR UPDATE NOWAIT")) {
                connection.setAutoCommit(false);
                lock.setObject(1, saved.getId());
                lock.executeQuery().close();
                connection.rollback();
            }
            return List.of(values);
        });

        service.indexTicket(tenant.getId(), saved.getId());

        assertEquals(1, embeddings.findAll().stream()
                .filter(embedding -> embedding.getTicketId().equals(saved.getId()))
                .count());
    }
}
