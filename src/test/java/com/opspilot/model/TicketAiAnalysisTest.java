package com.opspilot.model;

import com.opspilot.enums.AiAnalysisStatus;
import com.opspilot.enums.AiReviewStatus;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TicketAiAnalysisTest {

    private Ticket ticket;
    private TicketAiAnalysis analysis;

    @BeforeEach
    void setUp() {
        Tenant tenant = new Tenant("Tenant", "ticket-ai-domain");
        ReflectionTestUtils.setField(tenant, "id", UUID.randomUUID());
        User requester = new User(
                tenant,
                "Requester",
                "requester@ticket-ai.example",
                "password-hash",
                UserStatus.ACTIVE
        );
        ReflectionTestUtils.setField(requester, "id", UUID.randomUUID());
        ticket = new Ticket(
                requester,
                "Payment unavailable",
                "Customers receive error 500",
                TicketType.INCIDENT,
                TicketPriority.HIGH
        );
        ReflectionTestUtils.setField(ticket, "id", UUID.randomUUID());
        analysis = new TicketAiAnalysis(ticket, "qwen2.5:3b");
    }

    @Test
    void shouldStartPendingAndCompleteWithAiSuggestions() {
        UUID teamId = UUID.randomUUID();
        assertSame(ticket.getTenant(), analysis.getTenant());
        assertSame(ticket, analysis.getTicket());
        assertEquals(ticket.getId(), analysis.getTicketId());
        assertEquals("qwen2.5:3b", analysis.getModelName());
        assertEquals(AiAnalysisStatus.PENDING, analysis.getStatus());
        assertEquals(AiReviewStatus.PENDING, analysis.getReviewStatus());

        analysis.complete(
                TicketPriority.CRITICAL,
                TicketType.INCIDENT,
                teamId,
                "Payments unavailable",
                "Production outage",
                List.of(
                        "Check the payment service health",
                        "Inspect recent error logs"
                )
        );

        assertEquals(AiAnalysisStatus.COMPLETED, analysis.getStatus());
        assertEquals(TicketPriority.CRITICAL, analysis.getSuggestedPriority());
        assertEquals(TicketType.INCIDENT, analysis.getSuggestedType());
        assertEquals(teamId, analysis.getSuggestedTeamId());
        assertEquals("Payments unavailable", analysis.getSummary());
        assertEquals("Production outage", analysis.getReason());
        assertEquals(
                List.of(
                        "Check the payment service health",
                        "Inspect recent error logs"
                ),
                analysis.getSuggestedActions()
        );
    }

    @Test
    void shouldClearPreviousResultWhenRetryingWithAnotherModel() {
        UUID teamId = UUID.randomUUID();
        analysis.complete(
                TicketPriority.CRITICAL,
                TicketType.INCIDENT,
                teamId,
                "Old summary",
                "Old reason",
                List.of("Old action")
        );

        analysis.retry("llama3.2:3b");

        assertEquals(AiAnalysisStatus.PENDING, analysis.getStatus());
        assertEquals("llama3.2:3b", analysis.getModelName());
        assertNull(analysis.getSuggestedPriority());
        assertNull(analysis.getSuggestedType());
        assertNull(analysis.getSuggestedTeamId());
        assertNull(analysis.getSummary());
        assertNull(analysis.getReason());
        assertNull(analysis.getSuggestedActions());
    }

    @Test
    void shouldMarkAnalysisAsFailed() {
        analysis.fail();

        assertEquals(AiAnalysisStatus.FAILED, analysis.getStatus());
    }

    @Test
    void shouldInitializeAndUpdateAuditTimestamps() {
        ReflectionTestUtils.invokeMethod(analysis, "prePersist");
        Instant createdAt = analysis.getCreatedAt();
        Instant updatedAt = analysis.getUpdatedAt();

        assertNotNull(createdAt);
        assertNotNull(updatedAt);
        assertEquals(ticket.getId(), analysis.getTicketId());

        ReflectionTestUtils.invokeMethod(analysis, "preUpdate");

        assertEquals(createdAt, analysis.getCreatedAt());
        assertTrue(!analysis.getUpdatedAt().isBefore(updatedAt));
    }
}
