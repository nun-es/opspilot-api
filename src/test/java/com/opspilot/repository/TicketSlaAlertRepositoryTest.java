package com.opspilot.repository;

import com.opspilot.enums.RoleName;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.model.*;
import com.opspilot.service.SlaMonitoringService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@Testcontainers
@Import(SlaMonitoringService.class)
class TicketSlaAlertRepositoryTest extends PostgresIntegrationTest {

    @Autowired TicketSlaAlertRepository alertRepository;
    @Autowired TicketRepository ticketRepository;
    @Autowired TenantRepository tenantRepository;
    @Autowired UserRepository userRepository;
    @Autowired UserRoleRepository userRoleRepository;
    @Autowired RoleRepository roleRepository;
    @Autowired ManagedServiceRepository managedServiceRepository;
    @Autowired SlaPolicyRepository slaPolicyRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired TeamMemberRepository teamMemberRepository;
    @Autowired SlaMonitoringService monitoringService;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired EntityManager entityManager;
    @Autowired PlatformTransactionManager transactionManager;

    @Test
    void generatesWarningAndBreachForEachOutstandingObligation() {
        Fixture warning = fixture("warning");
        setDeadlines(warning.ticket().getId(),
                Instant.now().plusSeconds(300), Instant.now().minusSeconds(1),
                Instant.now().plusSeconds(900), Instant.now().minusSeconds(1));

        assertEquals(2, monitoringService.checkExpiringSlas());
        List<TicketSlaAlert> warningAlerts = alertRepository.findByTenant_Id(
                warning.tenant().getId(), org.springframework.data.domain.Pageable.unpaged()
        ).getContent();
        assertEquals(Set.of(
                        TicketSlaAlert.Kind.FIRST_RESPONSE_WARNING,
                        TicketSlaAlert.Kind.RESOLUTION_WARNING),
                kinds(warningAlerts));
        assertTrue(warningAlerts.stream().allMatch(alert ->
                alert.getRecipientUserId().equals(warning.assignee().getId())));

        Fixture breach = fixture("breach");
        setDeadlines(breach.ticket().getId(),
                Instant.now().minusSeconds(2), Instant.now().minusSeconds(60),
                Instant.now().minusSeconds(2), Instant.now().minusSeconds(60));

        assertEquals(2, monitoringService.checkBreachedSlas());
        List<TicketSlaAlert> breachAlerts = alertRepository.findByTenant_Id(
                breach.tenant().getId(), org.springframework.data.domain.Pageable.unpaged()
        ).getContent();
        assertEquals(Set.of(
                        TicketSlaAlert.Kind.FIRST_RESPONSE_BREACH,
                        TicketSlaAlert.Kind.RESOLUTION_BREACH),
                kinds(breachAlerts));
        assertTrue(breachAlerts.stream().allMatch(alert ->
                alert.getRecipientUserId().equals(breach.manager().getId())));
    }

    @Test
    void ignoresFulfilledAndFinalizedTickets() {
        Fixture fulfilled = fixture("fulfilled");
        setDeadlines(fulfilled.ticket().getId(),
                Instant.now().minusSeconds(1), Instant.now().minusSeconds(60),
                Instant.now().plusSeconds(600), Instant.now().plusSeconds(480));
        jdbcTemplate.update("UPDATE tickets SET first_response_at = CURRENT_TIMESTAMP WHERE id = ?",
                fulfilled.ticket().getId());

        Fixture finalized = fixture("finalized");
        setDeadlines(finalized.ticket().getId(),
                Instant.now().minusSeconds(1), Instant.now().minusSeconds(60),
                Instant.now().minusSeconds(1), Instant.now().minusSeconds(60));
        jdbcTemplate.update("UPDATE tickets SET status = 'CANCELLED' WHERE id = ?",
                finalized.ticket().getId());

        assertEquals(0, monitoringService.checkExpiringSlas());
        assertEquals(0, monitoringService.checkBreachedSlas());
        assertTrue(alertRepository.findByTenant_Id(
                fulfilled.tenant().getId(), org.springframework.data.domain.Pageable.unpaged()
        ).isEmpty());
        assertTrue(alertRepository.findByTenant_Id(
                finalized.tenant().getId(), org.springframework.data.domain.Pageable.unpaged()
        ).isEmpty());
    }

    @Test
    void policyEditsDoNotMoveSnapshotWarningThresholdsAndRunsAreIdempotent() {
        Fixture fixture = fixture("policy-edit");
        setDeadlines(fixture.ticket().getId(),
                Instant.now().plusSeconds(600), Instant.now().plusSeconds(300),
                Instant.now().plusSeconds(1200), Instant.now().plusSeconds(600));
        fixture.policy().update("Edited", TicketPriority.HIGH, 1, 2);
        slaPolicyRepository.saveAndFlush(fixture.policy());

        assertEquals(0, monitoringService.checkExpiringSlas());

        jdbcTemplate.update("""
                UPDATE tickets
                SET first_response_warning_at = CURRENT_TIMESTAMP - INTERVAL '1 second',
                    resolution_warning_at = CURRENT_TIMESTAMP - INTERVAL '1 second'
                WHERE id = ?
                """, fixture.ticket().getId());
        assertEquals(2, monitoringService.checkExpiringSlas());
        assertEquals(0, monitoringService.checkExpiringSlas());
        assertEquals(2, alertRepository.findByTenant_Id(
                fixture.tenant().getId(), org.springframework.data.domain.Pageable.unpaged()
        ).getTotalElements());
    }

    @Test
    void scopesAlertsByTenantAndDatabaseConstraintRejectsDuplicateCycle() {
        Fixture tenantA = fixture("tenant-a");
        Fixture tenantB = fixture("tenant-b");
        Instant dueAt = Instant.now().plusSeconds(300);
        TicketSlaAlert first = alertRepository.saveAndFlush(new TicketSlaAlert(
                tenantA.ticket(), tenantA.assignee(),
                TicketSlaAlert.Kind.RESOLUTION_WARNING, dueAt
        ));
        entityManager.clear();

        assertEquals(1, alertRepository.findByTenant_Id(
                tenantA.tenant().getId(), org.springframework.data.domain.Pageable.unpaged()
        ).getTotalElements());
        assertEquals(0, alertRepository.findByTenant_Id(
                tenantB.tenant().getId(), org.springframework.data.domain.Pageable.unpaged()
        ).getTotalElements());
        assertNotNull(first.getId());
        assertThrows(DataIntegrityViolationException.class, () ->
                alertRepository.saveAndFlush(new TicketSlaAlert(
                        tenantA.ticket(), tenantA.assignee(),
                        TicketSlaAlert.Kind.RESOLUTION_WARNING, dueAt
                )));
    }

    @Test
    void agentReadQueriesRequireDirectAssignmentOrTeamMembershipInsideTenant() {
        Fixture direct = fixture("agent-direct");
        TicketSlaAlert directAlert = alertRepository.saveAndFlush(new TicketSlaAlert(
                direct.ticket(), direct.assignee(),
                TicketSlaAlert.Kind.RESOLUTION_WARNING, Instant.now().plusSeconds(300)
        ));
        User unrelatedAgent = userRepository.saveAndFlush(new User(
                direct.tenant(), "Unrelated Agent",
                "unrelated-" + UUID.randomUUID() + "@example.com",
                "hash", UserStatus.ACTIVE
        ));

        assertEquals(1, alertRepository.findAgentAccessible(
                direct.tenant().getId(), direct.assignee().getId(),
                org.springframework.data.domain.Pageable.unpaged()).getTotalElements());
        assertTrue(alertRepository.findAgentAccessibleById(
                directAlert.getId(), direct.tenant().getId(), direct.assignee().getId()).isPresent());
        assertTrue(ticketRepository.findAgentAccessibleById(
                direct.ticket().getId(), direct.tenant().getId(), direct.assignee().getId()).isPresent());
        assertTrue(alertRepository.findAgentAccessibleById(
                directAlert.getId(), direct.tenant().getId(), unrelatedAgent.getId()).isEmpty());
        assertTrue(ticketRepository.findAgentAccessibleById(
                direct.ticket().getId(), direct.tenant().getId(), unrelatedAgent.getId()).isEmpty());

        Fixture byTeam = fixture("agent-team");
        User teamAgent = userRepository.saveAndFlush(new User(
                byTeam.tenant(), "Team Agent",
                "team-agent-" + UUID.randomUUID() + "@example.com",
                "hash", UserStatus.ACTIVE
        ));
        Team team = teamRepository.saveAndFlush(new Team(
                byTeam.tenant(), "Support " + UUID.randomUUID(), null
        ));
        teamMemberRepository.saveAndFlush(new TeamMember(team, teamAgent));
        byTeam.ticket().assignToUser(null);
        byTeam.ticket().assignToTeam(team);
        ticketRepository.saveAndFlush(byTeam.ticket());
        TicketSlaAlert teamAlert = alertRepository.saveAndFlush(new TicketSlaAlert(
                byTeam.ticket(), teamAgent,
                TicketSlaAlert.Kind.FIRST_RESPONSE_WARNING, Instant.now().plusSeconds(300)
        ));
        entityManager.clear();

        assertTrue(alertRepository.findAgentAccessibleById(
                teamAlert.getId(), byTeam.tenant().getId(), teamAgent.getId()).isPresent());
        assertTrue(ticketRepository.findAgentAccessibleById(
                byTeam.ticket().getId(), byTeam.tenant().getId(), teamAgent.getId()).isPresent());
        assertTrue(alertRepository.findAgentAccessibleById(
                directAlert.getId(), byTeam.tenant().getId(), teamAgent.getId()).isEmpty());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentMonitorsCreateOneCycleAndPublicationLockRecoversAfterRollback() throws Exception {
        Fixture fixture = fixture("concurrent");
        setDeadlines(fixture.ticket().getId(),
                Instant.now().plusSeconds(300), Instant.now().minusSeconds(1),
                Instant.now().plusSeconds(900), Instant.now().plusSeconds(600));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch start = new CountDownLatch(1);
            Callable<Integer> monitor = () -> {
                start.await(5, TimeUnit.SECONDS);
                return monitoringService.checkExpiringSlas();
            };
            Future<Integer> first = pool.submit(monitor);
            Future<Integer> second = pool.submit(monitor);
            start.countDown();

            assertEquals(1, first.get(10, TimeUnit.SECONDS)
                    + second.get(10, TimeUnit.SECONDS));
            assertEquals(1, alertRepository.count());

            TransactionTemplate transaction = new TransactionTemplate(transactionManager);
            CountDownLatch locked = new CountDownLatch(1);
            CountDownLatch rollback = new CountDownLatch(1);
            Future<?> failedPublisher = pool.submit(() -> assertThrows(
                    IllegalStateException.class,
                    () -> transaction.executeWithoutResult(status -> {
                        assertEquals(1, alertRepository.lockPendingForPublication(
                                Instant.now(), 10).size());
                        locked.countDown();
                        await(rollback);
                        throw new IllegalStateException("simulated broker failure");
                    })
            ));
            assertTrue(locked.await(5, TimeUnit.SECONDS));

            List<TicketSlaAlert> skippedLocked = transaction.execute(status ->
                    alertRepository.lockPendingForPublication(Instant.now(), 10));
            assertNotNull(skippedLocked);
            assertTrue(skippedLocked.isEmpty());

            rollback.countDown();
            failedPublisher.get(10, TimeUnit.SECONDS);
            List<TicketSlaAlert> recovered = transaction.execute(status ->
                    alertRepository.lockPendingForPublication(Instant.now(), 10));
            assertNotNull(recovered);
            assertEquals(1, recovered.size());
        } finally {
            pool.shutdownNow();
        }
    }

    private Fixture fixture(String suffix) {
        String unique = suffix + "-" + UUID.randomUUID();
        Tenant tenant = tenantRepository.saveAndFlush(
                new Tenant("Tenant " + suffix, unique));
        User requester = userRepository.saveAndFlush(new User(
                tenant, "Requester", "requester-" + unique + "@example.com",
                "hash", UserStatus.ACTIVE));
        User assignee = userRepository.saveAndFlush(new User(
                tenant, "Assignee", "assignee-" + unique + "@example.com",
                "hash", UserStatus.ACTIVE));
        User manager = userRepository.saveAndFlush(new User(
                tenant, "Manager", "manager-" + unique + "@example.com",
                "hash", UserStatus.ACTIVE));
        Role managerRole = roleRepository.findByName(RoleName.MANAGER).orElseThrow();
        userRoleRepository.saveAndFlush(new UserRole(manager, managerRole));
        ManagedService managedService = managedServiceRepository.saveAndFlush(
                new ManagedService(tenant, "Service " + unique, null));
        SlaPolicy policy = slaPolicyRepository.saveAndFlush(new SlaPolicy(
                tenant, managedService, "High", TicketPriority.HIGH, 30, 120));
        Ticket ticket = new Ticket(requester, "Incident", "Description",
                TicketType.INCIDENT, TicketPriority.HIGH);
        ticket.relateTo(managedService);
        ticket.assignTo(assignee);
        ticket.applySla(policy);
        ticket = ticketRepository.saveAndFlush(ticket);
        return new Fixture(tenant, assignee, manager, policy, ticket);
    }

    private void setDeadlines(UUID ticketId, Instant firstDue, Instant firstWarning,
                              Instant resolutionDue, Instant resolutionWarning) {
        jdbcTemplate.update("""
                UPDATE tickets
                SET first_response_due_at = ?, first_response_warning_at = ?,
                    resolution_due_at = ?, resolution_warning_at = ?
                WHERE id = ?
                """, Timestamp.from(firstDue), Timestamp.from(firstWarning),
                Timestamp.from(resolutionDue), Timestamp.from(resolutionWarning), ticketId);
        entityManager.clear();
    }

    private Set<TicketSlaAlert.Kind> kinds(List<TicketSlaAlert> alerts) {
        return alerts.stream().map(TicketSlaAlert::getKind).collect(Collectors.toSet());
    }

    private void await(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting for test coordination");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(exception);
        }
    }

    private record Fixture(Tenant tenant, User assignee, User manager,
                           SlaPolicy policy, Ticket ticket) {
    }
}
