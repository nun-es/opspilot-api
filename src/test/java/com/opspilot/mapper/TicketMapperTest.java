package com.opspilot.mapper;

import com.opspilot.dto.response.TicketResponse;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.User;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TicketMapperTest {

    private final TicketMapper mapper = Mappers.getMapper(TicketMapper.class);

    @Test
    void shouldMapResolutionDescriptionToResponse() {
        Tenant tenant = new Tenant("Tenant", "ticket-mapper");
        ReflectionTestUtils.setField(tenant, "id", UUID.randomUUID());
        User requester = new User(
                tenant,
                "Requester",
                "requester@ticket-mapper.example",
                "password-hash",
                UserStatus.ACTIVE
        );
        ReflectionTestUtils.setField(requester, "id", UUID.randomUUID());
        Ticket ticket = new Ticket(
                requester,
                "Ticket",
                "Description",
                TicketType.INCIDENT,
                TicketPriority.HIGH
        );
        ticket.resolve("Restarted the payment worker");

        TicketResponse response = mapper.toResponse(ticket);

        assertEquals("Restarted the payment worker", response.resolutionDescription());
        assertEquals(ticket.getResolvedAt(), response.resolvedAt());
    }
}
