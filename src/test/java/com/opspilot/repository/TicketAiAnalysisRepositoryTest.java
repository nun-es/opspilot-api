package com.opspilot.repository;

import com.opspilot.enums.AiAnalysisStatus;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.model.Team;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketAiAnalysis;
import com.opspilot.model.User;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@DataJpaTest
@Testcontainers
class TicketAiAnalysisRepositoryTest extends PostgresIntegrationTest {

    @Autowired
    private TicketAiAnalysisRepository analysisRepository;
    @Autowired
    private TicketRepository ticketRepository;
    @Autowired
    private TenantRepository tenantRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private TeamRepository teamRepository;
    @Autowired
    private EntityManager entityManager;

    @Test
    void shouldPersistCompletedAnalysisAndScopeLookupByTenant() {
        Tenant tenant = tenantRepository.saveAndFlush(
                new Tenant("Tenant", "ticket-ai-repository")
        );
        Tenant anotherTenant = tenantRepository.saveAndFlush(
                new Tenant("Another tenant", "ticket-ai-repository-other")
        );
        Team suggestedTeam = teamRepository.saveAndFlush(
                new Team(tenant, "Platform", "Payment platform support")
        );
        User requester = userRepository.saveAndFlush(new User(
                tenant,
                "Requester",
                "requester@ticket-ai-repository.example",
                "password-hash",
                UserStatus.ACTIVE
        ));
        Ticket ticket = ticketRepository.saveAndFlush(new Ticket(
                requester,
                "Payment unavailable",
                "Customers receive error 500",
                TicketType.INCIDENT,
                TicketPriority.HIGH
        ));
        Ticket reference = new Ticket(requester, "Earlier failure", "Same symptom",
                TicketType.INCIDENT, TicketPriority.HIGH);
        reference.resolve("Restarted worker");
        reference = ticketRepository.saveAndFlush(reference);
        TicketAiAnalysis analysis = new TicketAiAnalysis(ticket, "qwen2.5:3b");
        analysis.setReferencedTickets(List.of(reference.getId()));
        analysis.complete(
                TicketPriority.CRITICAL,
                TicketType.INCIDENT,
                suggestedTeam.getId(),
                "Payments unavailable",
                "Production outage",
                List.of(
                        "Check the payment service health",
                        "Inspect recent error logs"
                )
        );
        TicketAiAnalysis saved = analysisRepository.saveAndFlush(analysis);
        entityManager.clear();

        TicketAiAnalysis reloaded = analysisRepository
                .findByTicketIdAndTenantId(ticket.getId(), tenant.getId())
                .orElseThrow();

        assertEquals(saved.getId(), reloaded.getId());
        assertEquals(ticket.getId(), reloaded.getTicketId());
        assertEquals(tenant.getId(), reloaded.getTenant().getId());
        assertEquals(AiAnalysisStatus.COMPLETED, reloaded.getStatus());
        assertEquals(TicketPriority.CRITICAL, reloaded.getSuggestedPriority());
        assertEquals(TicketType.INCIDENT, reloaded.getSuggestedType());
        assertEquals(suggestedTeam.getId(), reloaded.getSuggestedTeamId());
        assertEquals("Payments unavailable", reloaded.getSummary());
        assertEquals("Production outage", reloaded.getReason());
        assertEquals(
                List.of(
                        "Check the payment service health",
                        "Inspect recent error logs"
                ),
                reloaded.getSuggestedActions()
        );
        assertEquals("qwen2.5:3b", reloaded.getModelName());
        assertEquals(java.util.Set.of(reference.getId()), reloaded.getReferencedTicketIds());
        assertNotNull(reloaded.getCreatedAt());
        assertNotNull(reloaded.getUpdatedAt());
        assertFalse(analysisRepository.findByTicketIdAndTenantId(
                ticket.getId(), anotherTenant.getId()
        ).isPresent());
    }
}
