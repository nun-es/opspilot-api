package com.opspilot.repository;

import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketStatus;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.model.ManagedService;
import com.opspilot.model.SlaPolicy;
import com.opspilot.model.Team;
import com.opspilot.model.TeamMember;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.User;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.data.domain.PageRequest;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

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
    private TeamMemberRepository teamMemberRepository;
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

    @Test
    void shouldPageFilterSearchSortAndSummarizeInsideTenant() {
        Tenant tenant = tenantRepository.saveAndFlush(new Tenant("Paging tenant", "ticket-paging"));
        Tenant other = tenantRepository.saveAndFlush(new Tenant("Other paging tenant", "ticket-paging-other"));
        User requester = userRepository.saveAndFlush(new User(tenant, "Requester", "paging@ticket.example", "hash", UserStatus.ACTIVE));
        User outsider = userRepository.saveAndFlush(new User(other, "Outsider", "other-paging@ticket.example", "hash", UserStatus.ACTIVE));
        Team team = teamRepository.saveAndFlush(new Team(tenant, "Paging team", null));
        for (int index = 0; index < 12; index++) {
            Ticket ticket = new Ticket(requester, index % 2 == 0 ? "Erro de pagamento " + index : "Acesso " + index,
                    "Details", TicketType.INCIDENT, index % 2 == 0 ? TicketPriority.HIGH : TicketPriority.LOW);
            if (index < 6) ticket.assignTo(team);
            if (index == 0) ticket.startProgress();
            if (index >= 8) ticket.resolve("Solved");
            ticketRepository.save(ticket);
        }
        ticketRepository.save(new Ticket(outsider, "Erro de outro tenant", "Details", TicketType.INCIDENT, TicketPriority.HIGH));
        ticketRepository.flush();
        entityManager.clear();

        var first = ticketRepository.findPageIds(tenant.getId(), null, null, null, "", "", "created-desc", PageRequest.of(0, 5));
        var second = ticketRepository.findPageIds(tenant.getId(), null, null, null, "", "", "created-desc", PageRequest.of(1, 5));
        assertEquals(12, first.getTotalElements());
        assertEquals(3, first.getTotalPages());
        assertEquals(5, first.getContent().size());
        assertTrue(first.getContent().stream().noneMatch(second.getContent()::contains));
        var highest = ticketRepository.findPageIds(tenant.getId(), null, null, null,
                "", "", "priority-desc", PageRequest.of(0, 1));
        var lowest = ticketRepository.findPageIds(tenant.getId(), null, null, null,
                "", "", "priority-asc", PageRequest.of(0, 1));
        assertEquals(TicketPriority.HIGH, ticketRepository.findById(highest.getContent().getFirst()).orElseThrow().getPriority());
        assertEquals(TicketPriority.LOW, ticketRepository.findById(lowest.getContent().getFirst()).orElseThrow().getPriority());
        assertEquals(2, ticketRepository.findPageIds(tenant.getId(), "OPEN", "HIGH", team.getId(),
                "erro", "erro", "priority-desc", PageRequest.of(0, 10)).getTotalElements());
        String identifier = first.getContent().getFirst().toString().replace("-", "").substring(0, 8);
        assertEquals(1, ticketRepository.findPageIds(tenant.getId(), null, null, null,
                identifier, identifier, "created-desc", PageRequest.of(0, 10)).getTotalElements());
        assertTrue(ticketRepository.findPageIds(other.getId(), "OPEN", "LOW", null,
                "", "", "created-asc", PageRequest.of(0, 10)).isEmpty());
        assertTrue(ticketRepository.findPageIds(tenant.getId(), null, null, null,
                "", "", "created-desc", PageRequest.of(4, 10)).isEmpty());
        var summary = ticketRepository.summarize(tenant.getId());
        assertEquals(12, summary.getTotal());
        assertEquals(8, summary.getActive());
        assertEquals(4, summary.getUrgent());
    }

    @Test
    void shouldScopeCustomerAndAgentQueriesWithinTheOrganization() {
        Tenant tenant = tenantRepository.saveAndFlush(
                new Tenant("Access tenant", "ticket-access"));
        Tenant otherTenant = tenantRepository.saveAndFlush(
                new Tenant("Other access tenant", "ticket-access-other"));
        User customer = userRepository.saveAndFlush(new User(
                tenant, "Customer", "customer@access.example", "hash", UserStatus.ACTIVE));
        User anotherCustomer = userRepository.saveAndFlush(new User(
                tenant, "Another customer", "customer2@access.example", "hash", UserStatus.ACTIVE));
        User agent = userRepository.saveAndFlush(new User(
                tenant, "Agent", "agent@access.example", "hash", UserStatus.ACTIVE));
        User outsider = userRepository.saveAndFlush(new User(
                otherTenant, "Outsider", "outsider@access.example", "hash", UserStatus.ACTIVE));
        Team team = teamRepository.saveAndFlush(new Team(tenant, "Access team", null));
        teamMemberRepository.saveAndFlush(new TeamMember(team, agent));

        Ticket requested = ticketRepository.save(new Ticket(
                customer, "Customer ticket", "Details", TicketType.QUESTION, TicketPriority.LOW));
        Ticket direct = new Ticket(
                anotherCustomer, "Direct assignment", "Details", TicketType.INCIDENT, TicketPriority.HIGH);
        direct.assignTo(agent);
        ticketRepository.save(direct);
        Ticket teamAssigned = new Ticket(
                anotherCustomer, "Team assignment", "Details", TicketType.PROBLEM, TicketPriority.CRITICAL);
        teamAssigned.assignTo(team);
        ticketRepository.save(teamAssigned);
        ticketRepository.save(new Ticket(
                outsider, "Other tenant ticket", "Details", TicketType.INCIDENT, TicketPriority.HIGH));
        ticketRepository.flush();
        entityManager.clear();

        var customerPage = ticketRepository.findAccessiblePageIds(
                tenant.getId(), customer.getId(), "REQUESTED", null, null, null,
                "", "", "created-desc", PageRequest.of(0, 10));
        assertEquals(List.of(requested.getId()), customerPage.getContent());
        assertEquals(1, customerPage.getTotalElements());

        var agentPage = ticketRepository.findAccessiblePageIds(
                tenant.getId(), agent.getId(), "ASSIGNED", null, null, null,
                "", "", "created-desc", PageRequest.of(0, 10));
        assertEquals(2, agentPage.getTotalElements());
        assertTrue(agentPage.getContent().containsAll(List.of(direct.getId(), teamAssigned.getId())));

        var customerSummary = ticketRepository.summarizeAccessible(
                tenant.getId(), customer.getId(), "REQUESTED");
        assertEquals(1, customerSummary.getTotal());
        var agentSummary = ticketRepository.summarizeAccessible(
                tenant.getId(), agent.getId(), "ASSIGNED");
        assertEquals(2, agentSummary.getTotal());

        assertTrue(ticketRepository.findAccessiblePageIds(
                otherTenant.getId(), customer.getId(), "REQUESTED", null, null, null,
                "", "", "created-desc", PageRequest.of(0, 10)).isEmpty());
    }
}
