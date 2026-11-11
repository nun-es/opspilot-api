package com.opspilot.service;

import com.opspilot.dto.ai.TicketAiResult;
import com.opspilot.enums.AiAnalysisStatus;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.exception.TicketAiAnalysisInProgressException;
import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.mapper.TicketAiAnalysisMapper;
import com.opspilot.model.ManagedService;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.User;
import com.opspilot.repository.ManagedServiceRepository;
import com.opspilot.repository.TenantRepository;
import com.opspilot.repository.TicketAiAnalysisRepository;
import com.opspilot.repository.TicketRepository;
import com.opspilot.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@Testcontainers
@Import(TicketAiAnalysisPersistenceService.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TicketAiAnalysisConcurrencyIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private TenantRepository tenantRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private ManagedServiceRepository managedServiceRepository;
    @Autowired
    private TicketRepository ticketRepository;
    @Autowired
    private TicketAiAnalysisRepository analysisRepository;
    @Autowired
    private TicketAiAnalysisPersistenceService persistenceService;
    @MockitoBean
    private TicketAiAnalysisMapper mapper;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void concurrentDeliveriesCreateOneClaimAndOneAnalysis() throws Exception {
        Tenant tenant = tenantRepository.saveAndFlush(
                new Tenant("AI concurrency tenant", "ai-concurrency-tenant")
        );
        User requester = userRepository.saveAndFlush(new User(
                tenant,
                "Requester",
                "ai-concurrency@example.com",
                "password-hash",
                UserStatus.ACTIVE
        ));
        ManagedService managedService = managedServiceRepository.saveAndFlush(
                new ManagedService(tenant, "Payments", null)
        );
        Ticket ticket = new Ticket(
                requester,
                "Payment unavailable",
                "Customers receive error 500",
                TicketType.INCIDENT,
                TicketPriority.HIGH
        );
        ticket.relateTo(managedService);
        Ticket saved = ticketRepository.saveAndFlush(ticket);

        CyclicBarrier start = new CyclicBarrier(2);
        var executor = Executors.newFixedThreadPool(2);
        List<Object> results;
        try {
            var first = executor.submit(() -> prepareAfterBarrier(start, saved, tenant));
            var second = executor.submit(() -> prepareAfterBarrier(start, saved, tenant));
            results = List.of(
                    first.get(10, TimeUnit.SECONDS),
                    second.get(10, TimeUnit.SECONDS)
            );
        } finally {
            executor.shutdownNow();
        }

        assertEquals(
                1,
                results.stream()
                        .filter(TicketAiAnalysisPersistenceService.Preparation.class::isInstance)
                        .count(),
                () -> "Unexpected concurrent results: " + results.stream()
                        .map(result -> result.getClass().getName() + ": " + result)
                        .toList()
        );
        Object rejected = results.stream()
                .filter(TicketAiAnalysisInProgressException.class::isInstance)
                .findFirst()
                .orElseThrow();
        assertInstanceOf(TicketAiAnalysisInProgressException.class, rejected);
        assertTrue(analysisRepository.findByTicketIdAndTenantId(saved.getId(), tenant.getId()).isPresent());
    }

    @Test
    void oldWorkerTerminalFailureCannotInvalidateNewWorkersClaim() throws Exception {
        Ticket ticket = newTicket();
        UUID id = ticket.getId();
        UUID tenantId = ticket.getTenant().getId();
        var oldClaim = persistenceService.prepare(id, tenantId);
        CountDownLatch released = new CountDownLatch(1);
        CountDownLatch claimed = new CountDownLatch(1);
        CountDownLatch terminalAttempted = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var oldWorker = executor.submit(() -> {
                persistenceService.releaseClaim(id, tenantId, oldClaim.processingToken());
                released.countDown();
                await(claimed);
                // Exactly the original race: retry exhaustion happens AFTER a
                // different delivery has committed its new processing token.
                persistenceService.markFailed(id, tenantId);
                persistenceService.markFailedForClaim(id, tenantId, oldClaim.processingToken());
                persistenceService.releaseClaim(id, tenantId, oldClaim.processingToken());
                terminalAttempted.countDown();
            });
            var newWorker = executor.submit(() -> {
                await(released);
                var current = persistenceService.prepare(id, tenantId);
                assertNotEquals(oldClaim.processingToken(), current.processingToken());
                claimed.countDown();
                await(terminalAttempted);
                var persisted = analysisRepository.findByTicketIdAndTenantId(id, tenantId).orElseThrow();
                assertEquals(current.processingToken(), persisted.getProcessingToken());
                assertEquals(AiAnalysisStatus.PENDING, persisted.getStatus());
                persistenceService.complete(id, tenantId, result(), List.of(), current.processingToken());
            });
            oldWorker.get(15, TimeUnit.SECONDS);
            newWorker.get(15, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
        assertEquals(AiAnalysisStatus.COMPLETED,
                analysisRepository.findByTicketIdAndTenantId(id, tenantId).orElseThrow().getStatus());
    }

    @Test
    void expiredClaimCanBeTakenOverAndOldTokenCannotMutateIt() {
        Ticket ticket = newTicket();
        UUID id = ticket.getId();
        UUID tenantId = ticket.getTenant().getId();
        var oldClaim = persistenceService.prepare(id, tenantId);
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            var analysis = analysisRepository.findForProcessing(id, tenantId).orElseThrow();
            analysis.claimProcessing(oldClaim.processingToken(), Instant.now().minusSeconds(1));
            analysisRepository.saveAndFlush(analysis);
        });
        var current = persistenceService.prepare(id, tenantId);
        assertNotEquals(oldClaim.processingToken(), current.processingToken());
        assertThrows(TicketAiAnalysisInProgressException.class,
                () -> persistenceService.complete(id, tenantId, result(), List.of(), oldClaim.processingToken()));
        persistenceService.releaseClaim(id, tenantId, oldClaim.processingToken());
        persistenceService.markFailedForClaim(id, tenantId, oldClaim.processingToken());
        persistenceService.markFailed(id, tenantId);
        persistenceService.complete(id, tenantId, result(), List.of(), current.processingToken());
        assertEquals(AiAnalysisStatus.COMPLETED,
                analysisRepository.findByTicketIdAndTenantId(id, tenantId).orElseThrow().getStatus());
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(5, TimeUnit.SECONDS), "Worker coordination timed out");
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new AssertionError(failure);
        }
    }

    private static TicketAiResult result() {
        return new TicketAiResult(TicketPriority.HIGH, TicketType.INCIDENT, null,
                List.of("Inspect logs"), "Summary", "Reason");
    }

    private Ticket newTicket() {
        String suffix = UUID.randomUUID().toString();
        Tenant tenant = tenantRepository.saveAndFlush(new Tenant("Tenant", "tenant-" + suffix));
        User requester = userRepository.saveAndFlush(new User(tenant, "Requester",
                suffix + "@example.com", "hash", UserStatus.ACTIVE));
        ManagedService service = managedServiceRepository.saveAndFlush(new ManagedService(tenant, "Payments", null));
        Ticket ticket = new Ticket(requester, "Payment unavailable", "Error 500", TicketType.INCIDENT, TicketPriority.HIGH);
        ticket.relateTo(service);
        return ticketRepository.saveAndFlush(ticket);
    }

    private Object prepareAfterBarrier(
            CyclicBarrier start,
            Ticket ticket,
            Tenant tenant
    ) throws Exception {
        start.await(5, TimeUnit.SECONDS);
        try {
            return persistenceService.prepare(ticket.getId(), tenant.getId());
        } catch (RuntimeException failure) {
            return failure;
        }
    }
}
