package com.opspilot.repository;

import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketStatus;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.model.ManagedService;
import com.opspilot.model.SlaPolicy;
import com.opspilot.model.Team;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.User;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@Testcontainers
class TicketRepositoryTest extends PostgresIntegrationTest {

    @Autowired
    private TicketRepository ticketRepository;
    @Autowired
    private TenantRepository tenantRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private ManagedServiceRepository managedServiceRepository;
    @Autowired
    private TeamRepository teamRepository;
    @Autowired
    private SlaPolicyRepository slaPolicyRepository;
    @Autowired
    private EntityManager entityManager;

    @Test
    void shouldPersistTicketRelationshipsAndScopeQueriesByTenant() {
        Tenant tenant = tenantRepository.saveAndFlush(
                new Tenant("Tenant", "ticket-repository")
        );
        Tenant anotherTenant = tenantRepository.saveAndFlush(
                new Tenant("Another Tenant", "ticket-repository-other")
        );
        User requester = userRepository.saveAndFlush(new User(
                tenant,
                "Requester",
                "requester@ticket.example",
                "password-hash",
                UserStatus.ACTIVE
        ));
        ManagedService managedService = managedServiceRepository.saveAndFlush(
                new ManagedService(tenant, "Payments", null)
        );
        Team team = teamRepository.saveAndFlush(
                new Team(tenant, "Payments Support", null)
        );
        SlaPolicy slaPolicy = slaPolicyRepository.saveAndFlush(new SlaPolicy(
                tenant,
                managedService,
                "High incidents",
                TicketPriority.HIGH,
                30,
                240
        ));
        Ticket ticket = new Ticket(
                requester,
                "Error processing payment",
                "Payment returns error 500",
                TicketType.INCIDENT,
                TicketPriority.HIGH
        );
        ticket.relateTo(managedService);
        ticket.assignTo(team);
        ticket.applySla(slaPolicy);
        ticket.markFirstResponse();
        ticket.resolve("Restarted the payment worker");
        Instant firstResponseDueAt = ticket.getFirstResponseDueAt();
        Instant firstResponseAt = ticket.getFirstResponseAt();
        Instant resolutionDueAt = ticket.getResolutionDueAt();
        Instant resolvedAt = ticket.getResolvedAt();

        Ticket saved = ticketRepository.saveAndFlush(ticket);
        entityManager.clear();

        Ticket reloaded = ticketRepository.findByIdAndTenantId(
                saved.getId(), tenant.getId()
        ).orElseThrow();
        assertEquals(requester.getId(), reloaded.getRequester().getId());
        assertEquals(managedService.getId(), reloaded.getService().getId());
        assertEquals(team.getId(), reloaded.getAssignedTeam().getId());
        assertEquals(slaPolicy.getId(), reloaded.getSlaPolicy().getId());
        assertEquals(TicketStatus.RESOLVED, reloaded.getStatus());
        assertEquals("Restarted the payment worker", reloaded.getResolutionDescription());
        assertStoredInstant(firstResponseDueAt, reloaded.getFirstResponseDueAt());
        assertStoredInstant(firstResponseAt, reloaded.getFirstResponseAt());
        assertStoredInstant(resolutionDueAt, reloaded.getResolutionDueAt());
        assertStoredInstant(resolvedAt, reloaded.getResolvedAt());
        assertNotNull(reloaded.getCreatedAt());
        assertNotNull(reloaded.getUpdatedAt());
        assertEquals(1, ticketRepository.findAllByTenantId(tenant.getId()).size());
        assertTrue(ticketRepository.findAllByTenantId(anotherTenant.getId()).isEmpty());
        assertFalse(ticketRepository.findByIdAndTenantId(
                saved.getId(), anotherTenant.getId()
        ).isPresent());
    }

    private void assertStoredInstant(Instant expected, Instant actual) {
        assertTrue(Duration.between(expected, actual).abs().compareTo(
                Duration.ofNanos(1_000)
        ) <= 0);
    }
}
