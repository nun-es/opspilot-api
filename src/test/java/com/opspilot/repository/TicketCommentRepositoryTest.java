package com.opspilot.repository;

import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketComment;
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
class TicketCommentRepositoryTest extends PostgresIntegrationTest {

    @Autowired
    private TicketCommentRepository ticketCommentRepository;
    @Autowired
    private TicketRepository ticketRepository;
    @Autowired
    private TenantRepository tenantRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private EntityManager entityManager;

    @Test
    void shouldPersistAndListTicketCommentsChronologicallyWithinTenant() {
        Tenant tenant = tenantRepository.saveAndFlush(
                new Tenant("Tenant", "ticket-comment-repository")
        );
        User author = userRepository.saveAndFlush(new User(
                tenant,
                "Agent",
                "agent@ticket-comment.example",
                "password-hash",
                UserStatus.ACTIVE
        ));
        Ticket ticket = ticketRepository.saveAndFlush(new Ticket(
                author,
                "Ticket",
                "Description",
                TicketType.INCIDENT,
                TicketPriority.HIGH
        ));
        ticketCommentRepository.saveAndFlush(new TicketComment(
                ticket,
                author,
                "First comment",
                false
        ));
        ticketCommentRepository.saveAndFlush(new TicketComment(
                ticket,
                author,
                "Second comment",
                true
        ));
        entityManager.clear();

        List<TicketComment> comments = ticketCommentRepository
                .findAllByTicketIdAndTenant_IdOrderByCreatedAtAsc(
                        ticket.getId(),
                        tenant.getId()
                );

        assertEquals(2, comments.size());
        assertEquals("First comment", comments.get(0).getContent());
        assertEquals("Second comment", comments.get(1).getContent());
        assertEquals(author.getId(), comments.get(1).getAuthor().getId());
        assertNotNull(comments.get(0).getCreatedAt());
        assertNotNull(comments.get(0).getUpdatedAt());
        assertTrue(ticketCommentRepository
                .findAllByTicketIdAndTenant_IdOrderByCreatedAtAsc(
                        ticket.getId(),
                        UUID.randomUUID()
                )
                .isEmpty());
        List<TicketComment> publicComments = ticketCommentRepository
                .findAllByTicketIdAndTenant_IdAndInternalFalseOrderByCreatedAtAsc(
                        ticket.getId(),
                        tenant.getId()
                );
        assertEquals(1, publicComments.size());
        assertEquals("First comment", publicComments.getFirst().getContent());
    }
}
