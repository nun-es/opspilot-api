package com.opspilot.repository;

import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketHistory;
import com.opspilot.model.User;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@Testcontainers
class TicketHistoryRepositoryTest extends PostgresIntegrationTest {

    @Autowired
    private TicketHistoryRepository ticketHistoryRepository;
    @Autowired
    private TicketRepository ticketRepository;
    @Autowired
    private TenantRepository tenantRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private EntityManager entityManager;

    @Test
    void shouldPersistAndListTicketHistoryChronologicallyWithinTenant() {
        Tenant tenant = tenantRepository.saveAndFlush(
                new Tenant("Tenant", "ticket-history-repository")
        );
        User actor = userRepository.saveAndFlush(new User(
                tenant,
                "Agent",
                "agent@ticket-history.example",
                "password-hash",
                UserStatus.ACTIVE
        ));
        Ticket ticket = ticketRepository.saveAndFlush(new Ticket(
                actor,
                "Ticket",
                "Description",
                TicketType.INCIDENT,
                TicketPriority.HIGH
        ));
        ticketHistoryRepository.saveAndFlush(TicketHistory.create(
                ticket, actor, "TICKET_CREATED", null, null, null
        ));
        ticketHistoryRepository.saveAndFlush(TicketHistory.create(
                ticket,
                actor,
                "PRIORITY_CHANGED",
                "priority",
                "HIGH",
                "CRITICAL"
        ));
        entityManager.clear();

        List<TicketHistory> histories = ticketHistoryRepository
                .findAllByTicketIdAndTenant_IdOrderByCreatedAtAsc(
                        ticket.getId(), tenant.getId()
                );

        assertEquals(2, histories.size());
        assertEquals("TICKET_CREATED", histories.get(0).getAction());
        assertEquals("PRIORITY_CHANGED", histories.get(1).getAction());
        assertEquals(actor.getId(), histories.get(1).getUser().getId());
        assertNotNull(histories.get(0).getCreatedAt());
        assertTrue(ticketHistoryRepository
                .findAllByTicketIdAndTenant_IdOrderByCreatedAtAsc(
                        ticket.getId(), UUID.randomUUID()
                )
                .isEmpty());
    }
}
