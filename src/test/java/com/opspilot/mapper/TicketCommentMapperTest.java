package com.opspilot.mapper;

import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketComment;
import com.opspilot.model.User;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class TicketCommentMapperTest {

    private final TicketCommentMapper mapper = Mappers.getMapper(
            TicketCommentMapper.class
    );

    @Test
    void shouldMapCommentAndAuthorToResponse() {
        UUID commentId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        Instant createdAt = Instant.now();
        Instant updatedAt = createdAt.plusSeconds(30);
        Tenant tenant = new Tenant("Tenant", "ticket-comment-mapper");
        ReflectionTestUtils.setField(tenant, "id", UUID.randomUUID());
        User author = new User(
                tenant,
                "Support Agent",
                "agent@example.com",
                "password-hash",
                UserStatus.ACTIVE
        );
        ReflectionTestUtils.setField(author, "id", authorId);
        Ticket ticket = new Ticket(
                author,
                "Ticket",
                "Description",
                TicketType.INCIDENT,
                TicketPriority.HIGH
        );
        ReflectionTestUtils.setField(ticket, "id", UUID.randomUUID());
        TicketComment comment = new TicketComment(
                ticket,
                author,
                "We identified the cause.",
                false
        );
        ReflectionTestUtils.setField(comment, "id", commentId);
        ReflectionTestUtils.setField(comment, "createdAt", createdAt);
        ReflectionTestUtils.setField(comment, "updatedAt", updatedAt);

        var response = mapper.toResponse(comment);

        assertEquals(commentId, response.id());
        assertEquals(authorId, response.authorId());
        assertEquals("Support Agent", response.authorName());
        assertEquals("We identified the cause.", response.content());
        assertFalse(response.internal());
        assertEquals(createdAt, response.createdAt());
        assertEquals(updatedAt, response.updatedAt());
    }
}
