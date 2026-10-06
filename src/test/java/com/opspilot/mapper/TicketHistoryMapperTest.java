package com.opspilot.mapper;

import com.opspilot.dto.response.TicketHistoryResponse;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketHistory;
import com.opspilot.model.User;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TicketHistoryMapperTest {

    private final TicketHistoryMapper mapper = Mappers.getMapper(
            TicketHistoryMapper.class
    );

    @Test
    void shouldMapHistoryAndActorToResponse() {
        UUID historyId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        Instant createdAt = Instant.now();
        Tenant tenant = new Tenant("Tenant", "ticket-history-mapper");
        ReflectionTestUtils.setField(tenant, "id", UUID.randomUUID());
        User actor = new User(
                tenant,
                "Support Agent",
                "agent@example.com",
                "password-hash",
                UserStatus.ACTIVE
        );
        ReflectionTestUtils.setField(actor, "id", actorId);
        Ticket ticket = new Ticket(
                actor,
                "Ticket",
                "Description",
                TicketType.INCIDENT,
                TicketPriority.HIGH
        );
        ReflectionTestUtils.setField(ticket, "id", ticketId);
        TicketHistory history = TicketHistory.create(
                ticket,
                actor,
                "PRIORITY_CHANGED",
                "priority",
                "HIGH",
                "CRITICAL"
        );
        ReflectionTestUtils.setField(history, "id", historyId);
        ReflectionTestUtils.setField(history, "createdAt", createdAt);

        TicketHistoryResponse response = mapper.toResponse(history);

        assertEquals(historyId, response.id());
        assertEquals("PRIORITY_CHANGED", response.action());
        assertEquals("priority", response.fieldName());
        assertEquals("HIGH", response.oldValue());
        assertEquals("CRITICAL", response.newValue());
        assertEquals(actorId, response.userId());
        assertEquals("Support Agent", response.userName());
        assertEquals(createdAt, response.createdAt());
    }
}
