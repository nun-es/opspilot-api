package com.opspilot.service;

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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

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
        assertEquals(1, analysisRepository.count());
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
