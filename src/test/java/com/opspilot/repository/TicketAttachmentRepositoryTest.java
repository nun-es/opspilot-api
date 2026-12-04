package com.opspilot.repository;

import com.opspilot.enums.AttachmentStatus;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketAttachment;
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
class TicketAttachmentRepositoryTest extends PostgresIntegrationTest {

    @Autowired
    private TicketAttachmentRepository attachmentRepository;
    @Autowired
    private TicketRepository ticketRepository;
    @Autowired
    private TenantRepository tenantRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private EntityManager entityManager;

    @Test
    void shouldPersistAttachmentWithDefaultsAndListChronologicallyWithinTenant() {
        Ticket ticket = createTicket("ticket-attachment-repository");
        UUID tenantId = ticket.getTenant().getId();
        TicketAttachment first = attachmentRepository.saveAndFlush(
                attachment(ticket, "first.png"));
        attachmentRepository.saveAndFlush(attachment(ticket, "second.png"));
        entityManager.clear();

        List<TicketAttachment> attachments = attachmentRepository
                .findAllByTicket_IdAndTicket_Tenant_IdOrderByCreatedAtAsc(
                        ticket.getId(), tenantId);

        assertNotNull(first.getId());
        assertNotNull(first.getCreatedAt());
        assertEquals(2, attachments.size());
        assertEquals("first.png", attachments.get(0).getOriginalFilename());
        assertEquals("second.png", attachments.get(1).getOriginalFilename());
        assertEquals(AttachmentStatus.PENDING_UPLOAD, attachments.get(0).getStatus());
    }

    @Test
    void shouldFindAttachmentOnlyForMatchingTicketAndTenant() {
        Ticket ticket = createTicket("ticket-attachment-scope");
        Ticket otherTicket = createTicket("ticket-attachment-scope-other");
        TicketAttachment attachment = attachmentRepository.saveAndFlush(
                attachment(ticket, "scoped.png"));
        entityManager.clear();

        assertTrue(attachmentRepository.findByIdAndTicket_IdAndTicket_Tenant_Id(
                attachment.getId(), ticket.getId(), ticket.getTenant().getId()).isPresent());
        assertTrue(attachmentRepository.findByIdAndTicket_IdAndTicket_Tenant_Id(
                attachment.getId(), otherTicket.getId(), ticket.getTenant().getId()).isEmpty());
        assertTrue(attachmentRepository.findByIdAndTicket_IdAndTicket_Tenant_Id(
                attachment.getId(), ticket.getId(), otherTicket.getTenant().getId()).isEmpty());
        assertTrue(attachmentRepository
                .findAllByTicket_IdAndTicket_Tenant_IdOrderByCreatedAtAsc(
                        ticket.getId(), otherTicket.getTenant().getId())
                .isEmpty());
    }

    private Ticket createTicket(String slug) {
        Tenant tenant = tenantRepository.saveAndFlush(new Tenant("Tenant", slug));
        User requester = userRepository.saveAndFlush(new User(
                tenant,
                "Requester",
                "requester@" + slug + ".example",
                "password-hash",
                UserStatus.ACTIVE
        ));
        return ticketRepository.saveAndFlush(new Ticket(
                requester,
                "Ticket",
                "Description",
                TicketType.INCIDENT,
                TicketPriority.HIGH
        ));
    }

    private TicketAttachment attachment(Ticket ticket, String filename) {
        return TicketAttachment.builder()
                .ticket(ticket)
                .originalFilename(filename)
                .storageKey("tickets/" + ticket.getId() + "/attachments/" + UUID.randomUUID())
                .contentType("image/png")
                .sizeBytes(1024L)
                .build();
    }
}
