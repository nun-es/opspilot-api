package com.opspilot.mapper;

import com.opspilot.enums.AttachmentStatus;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketAttachment;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

class TicketAttachmentMapperTest {

    private final TicketAttachmentMapper mapper = Mappers.getMapper(
            TicketAttachmentMapper.class
    );

    @Test
    void shouldMapAttachmentToResponseWithoutExposingStorageKey() {
        UUID attachmentId = UUID.randomUUID();
        OffsetDateTime createdAt = OffsetDateTime.now();
        TicketAttachment attachment = attachment(
                attachmentId, "report.pdf", AttachmentStatus.UPLOADED, createdAt);

        var response = mapper.toResponse(attachment);

        assertEquals(attachmentId, response.id());
        assertEquals("report.pdf", response.originalFilename());
        assertEquals("application/pdf", response.contentType());
        assertEquals(2048L, response.sizeBytes());
        assertEquals(AttachmentStatus.UPLOADED, response.status());
        assertEquals(createdAt, response.createdAt());
    }

    @Test
    void shouldMapAttachmentListPreservingOrder() {
        OffsetDateTime now = OffsetDateTime.now();
        TicketAttachment first = attachment(
                UUID.randomUUID(), "first.pdf", AttachmentStatus.READY, now);
        TicketAttachment second = attachment(
                UUID.randomUUID(), "second.pdf", AttachmentStatus.PENDING_UPLOAD, now);

        var responses = mapper.toResponseList(List.of(first, second));

        assertEquals(2, responses.size());
        assertEquals("first.pdf", responses.get(0).originalFilename());
        assertEquals("second.pdf", responses.get(1).originalFilename());
        assertEquals(AttachmentStatus.PENDING_UPLOAD, responses.get(1).status());
    }

    private TicketAttachment attachment(
            UUID id,
            String filename,
            AttachmentStatus status,
            OffsetDateTime createdAt
    ) {
        TicketAttachment attachment = new TicketAttachment(
                mock(Ticket.class),
                filename,
                "tickets/" + UUID.randomUUID() + "/attachments/" + UUID.randomUUID(),
                "application/pdf",
                2048L
        );
        // The mapper must handle every status, including ones no public method reaches.
        ReflectionTestUtils.setField(attachment, "status", status);
        ReflectionTestUtils.setField(attachment, "id", id);
        ReflectionTestUtils.setField(attachment, "createdAt", createdAt);
        return attachment;
    }
}
