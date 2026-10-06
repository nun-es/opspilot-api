package com.opspilot.model;

import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketStatus;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TicketTest {

    private Tenant tenant;
    private ManagedService managedService;
    private Ticket ticket;

    @BeforeEach
    void setUp() {
        tenant = new Tenant("Tenant", "ticket-domain");
        ReflectionTestUtils.setField(tenant, "id", UUID.randomUUID());
        User requester = user("Requester");
        managedService = new ManagedService(tenant, "Payments", null);
        ReflectionTestUtils.setField(managedService, "id", UUID.randomUUID());
        ticket = new Ticket(
                requester,
                "Original title",
                "Original description",
                TicketType.QUESTION,
                TicketPriority.LOW
        );
        ticket.relateTo(managedService);
    }

    @Test
    void shouldUpdateDetailsAndAssignmentsThroughDomainMethods() {
        User assignee = user("Agent");
        Team team = new Team(tenant, "Support", null);
        ReflectionTestUtils.setField(team, "id", UUID.randomUUID());

        ticket.updateDetails("Updated title", "Updated description", TicketType.INCIDENT);
        ticket.assignTo(assignee);
        ticket.assignTo(team);

        assertEquals("Updated title", ticket.getTitle());
        assertEquals("Updated description", ticket.getDescription());
        assertEquals(TicketType.INCIDENT, ticket.getType());
        assertSame(assignee, ticket.getAssignedUser());
        assertSame(team, ticket.getAssignedTeam());
    }

    @Test
    void shouldApplySlaAndChangePriority() {
        SlaPolicy slaPolicy = new SlaPolicy(
                tenant,
                managedService,
                "Critical",
                TicketPriority.CRITICAL,
                15,
                120
        );
        Instant before = Instant.now();

        ticket.changePriority(TicketPriority.CRITICAL);
        ticket.applySla(slaPolicy);

        assertEquals(TicketPriority.CRITICAL, ticket.getPriority());
        assertSame(slaPolicy, ticket.getSlaPolicy());
        assertEquals(Duration.ofMinutes(105), Duration.between(
                ticket.getFirstResponseDueAt(),
                ticket.getResolutionDueAt()
        ));
        assertTrue(!ticket.getFirstResponseDueAt().isBefore(before.plusSeconds(15 * 60)));
    }

    @Test
    void shouldManageLifecycleTimestamps() {
        ticket.startProgress();
        assertEquals(TicketStatus.IN_PROGRESS, ticket.getStatus());

        ticket.resolve();
        Instant resolvedAt = ticket.getResolvedAt();
        assertEquals(TicketStatus.RESOLVED, ticket.getStatus());
        assertTrue(resolvedAt != null);

        ticket.close();
        Instant closedAt = ticket.getClosedAt();
        assertEquals(TicketStatus.CLOSED, ticket.getStatus());
        assertTrue(closedAt != null);

        ticket.reopen();
        assertEquals(TicketStatus.OPEN, ticket.getStatus());
        assertNull(ticket.getResolvedAt());
        assertNull(ticket.getClosedAt());
    }

    @Test
    void shouldMarkFirstResponseOnlyOnce() {
        ticket.markFirstResponse();
        Instant firstResponseAt = ticket.getFirstResponseAt();

        ticket.markFirstResponse();

        assertSame(firstResponseAt, ticket.getFirstResponseAt());
    }

    @Test
    void shouldSupportRemainingExplicitStatuses() {
        ticket.markAssigned();
        assertEquals(TicketStatus.ASSIGNED, ticket.getStatus());

        ticket.waitForCustomer();
        assertEquals(TicketStatus.WAITING_FOR_CUSTOMER, ticket.getStatus());

        ticket.cancel();
        assertEquals(TicketStatus.CANCELLED, ticket.getStatus());
    }

    private User user(String name) {
        User user = new User(
                tenant,
                name,
                name.toLowerCase() + "@example.com",
                "password-hash",
                UserStatus.ACTIVE
        );
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        return user;
    }
}
