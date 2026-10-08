package com.opspilot.mapper;

import com.opspilot.dto.response.TicketAiAnalysisResponse;
import com.opspilot.enums.AiReviewStatus;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketAiAnalysis;
import com.opspilot.model.User;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TicketAiAnalysisMapperTest {

    private final TicketAiAnalysisMapper mapper = Mappers.getMapper(
            TicketAiAnalysisMapper.class
    );

    @Test
    void shouldMapAnalysisAndTicketIdToResponse() {
        UUID analysisId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        Instant createdAt = Instant.now().minusSeconds(10);
        Instant updatedAt = Instant.now();
        Tenant tenant = new Tenant("Tenant", "ticket-ai-mapper");
        User requester = new User(
                tenant,
                "Requester",
                "requester@mapper.example",
                "password-hash",
                UserStatus.ACTIVE
        );
        Ticket ticket = new Ticket(
                requester,
                "Payment unavailable",
                "Customers receive error 500",
                TicketType.INCIDENT,
                TicketPriority.HIGH
        );
        ReflectionTestUtils.setField(ticket, "id", ticketId);
        TicketAiAnalysis analysis = new TicketAiAnalysis(ticket, "qwen2.5:3b");
        analysis.complete(
                TicketPriority.CRITICAL,
                TicketType.INCIDENT,
                teamId,
                "Payments unavailable",
                "Production outage",
                List.of("Inspect recent error logs")
        );
        ReflectionTestUtils.setField(analysis, "id", analysisId);
        ReflectionTestUtils.setField(analysis, "createdAt", createdAt);
        ReflectionTestUtils.setField(analysis, "updatedAt", updatedAt);

        TicketAiAnalysisResponse response = mapper.toResponse(analysis);

        assertEquals(analysisId, response.id());
        assertEquals(ticketId, response.ticketId());
        assertEquals(TicketPriority.CRITICAL, response.suggestedPriority());
        assertEquals(TicketType.INCIDENT, response.suggestedType());
        assertEquals(teamId, response.suggestedTeamId());
        assertEquals("Payments unavailable", response.summary());
        assertEquals("Production outage", response.reason());
        assertEquals(
                List.of("Inspect recent error logs"),
                response.suggestedActions()
        );
        assertEquals(analysis.getStatus(), response.status());
        assertEquals(AiReviewStatus.PENDING, response.reviewStatus());
        assertEquals("qwen2.5:3b", response.modelName());
        assertEquals(createdAt, response.createdAt());
        assertEquals(updatedAt, response.updatedAt());
    }
}
