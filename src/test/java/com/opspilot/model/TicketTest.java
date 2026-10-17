package com.opspilot.model;

import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketStatus;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.exception.InvalidTicketStateException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
        assertEquals(Duration.ofMinutes(3), Duration.between(
                ticket.getFirstResponseWarningAt(),
                ticket.getFirstResponseDueAt()
        ));
        assertEquals(Duration.ofMinutes(24), Duration.between(
                ticket.getResolutionWarningAt(),
                ticket.getResolutionDueAt()
        ));
        assertTrue(!ticket.getFirstResponseDueAt().isBefore(before.plusSeconds(15 * 60)));
    }

    @Test
    void shouldNotRestartCompletedFirstResponseWhenSlaChanges() {
        SlaPolicy initial = new SlaPolicy(
                tenant, managedService, "Low", TicketPriority.LOW, 30, 120
        );
        SlaPolicy changed = new SlaPolicy(
                tenant, managedService, "Critical", TicketPriority.CRITICAL, 5, 60
        );
        ticket.applySla(initial);
        ticket.markFirstResponse();
        Instant completedDueAt = ticket.getFirstResponseDueAt();
        Instant completedWarningAt = ticket.getFirstResponseWarningAt();

        ticket.applySla(changed);

        assertEquals(completedDueAt, ticket.getFirstResponseDueAt());
        assertEquals(completedWarningAt, ticket.getFirstResponseWarningAt());
        assertEquals(Duration.ofMinutes(12), Duration.between(
                ticket.getResolutionWarningAt(), ticket.getResolutionDueAt()
        ));
    }

    @Test
    void shouldManageLifecycleTimestamps() {
        ticket.startProgress();
        assertEquals(TicketStatus.IN_PROGRESS, ticket.getStatus());

        ticket.resolve(" Applied the permanent fix ");
        Instant resolvedAt = ticket.getResolvedAt();
        assertEquals(TicketStatus.RESOLVED, ticket.getStatus());
        assertTrue(resolvedAt != null);
        assertEquals("Applied the permanent fix", ticket.getResolutionDescription());

        ticket.reopen();
        assertEquals(TicketStatus.OPEN, ticket.getStatus());
        assertNull(ticket.getResolvedAt());
        assertNull(ticket.getResolutionDescription());

        ticket.close();
        Instant closedAt = ticket.getClosedAt();
        assertEquals(TicketStatus.CLOSED, ticket.getStatus());
        assertTrue(closedAt != null);

        assertThrows(InvalidTicketStateException.class, ticket::reopen);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void shouldRejectBlankResolutionDescription(String resolutionDescription) {
        assertThrows(
                IllegalArgumentException.class,
                () -> ticket.resolve(resolutionDescription)
        );

        assertEquals(TicketStatus.OPEN, ticket.getStatus());
        assertNull(ticket.getResolvedAt());
        assertNull(ticket.getResolutionDescription());
    }

    @Test
    void shouldCloseActiveTicket() {
        ticket.close();

        assertEquals(TicketStatus.CLOSED, ticket.getStatus());
        assertTrue(ticket.getClosedAt() != null);
    }

    @ParameterizedTest
    @EnumSource(
            value = TicketStatus.class,
            names = {"RESOLVED", "CLOSED", "CANCELLED"}
    )
    void shouldNotResolveTerminalTicket(TicketStatus terminalStatus) {
        if (terminalStatus == TicketStatus.RESOLVED) {
            ticket.resolve("First resolution");
        } else if (terminalStatus == TicketStatus.CLOSED) {
            ticket.resolve("First resolution");
            ticket.close();
        } else {
            ticket.cancel();
        }

        assertThrows(
                InvalidTicketStateException.class,
                () -> ticket.resolve("Another resolution")
        );
    }

    @Test
    void shouldClearResolutionWhenReopeningResolvedTicket() {
        ticket.resolve("Applied the permanent fix");

        ticket.reopen();

        assertEquals(TicketStatus.OPEN, ticket.getStatus());
        assertNull(ticket.getResolvedAt());
        assertNull(ticket.getResolutionDescription());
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
