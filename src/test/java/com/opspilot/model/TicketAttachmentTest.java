package com.opspilot.model;

import com.opspilot.enums.AttachmentStatus;
import com.opspilot.exception.InvalidAttachmentStateException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class TicketAttachmentTest {

    private final Ticket ticket = mock(Ticket.class);

    @Test
    void newAttachmentIsAwaitingUpload() {
        TicketAttachment attachment = attachment();

        assertSame(ticket, attachment.getTicket());
        assertEquals("report.pdf", attachment.getOriginalFilename());
        assertEquals("tickets/1/attachments/2", attachment.getStorageKey());
        assertEquals("application/pdf", attachment.getContentType());
        assertEquals(2048L, attachment.getSizeBytes());
        assertEquals(AttachmentStatus.PENDING_UPLOAD, attachment.getStatus());
        assertDoesNotThrow(attachment::assertAwaitingUpload);
    }

    @Test
    void markUploadedMovesPendingAttachmentToUploaded() {
        TicketAttachment attachment = attachment();

        attachment.markUploaded();

        assertEquals(AttachmentStatus.UPLOADED, attachment.getStatus());
    }

    @Test
    void uploadedAttachmentCannotBeConfirmedAgain() {
        TicketAttachment attachment = attachment();
        attachment.markUploaded();

        InvalidAttachmentStateException exception = assertThrows(
                InvalidAttachmentStateException.class,
                attachment::markUploaded
        );

        assertEquals("Attachment is not awaiting upload confirmation", exception.getMessage());
        assertEquals(AttachmentStatus.UPLOADED, attachment.getStatus());
        assertThrows(InvalidAttachmentStateException.class, attachment::assertAwaitingUpload);
    }

    @Test
    void requiresAllDescriptiveFields() {
        assertThrows(NullPointerException.class, () ->
                new TicketAttachment(null, "a", "k", "t", 1L));
        assertThrows(NullPointerException.class, () ->
                new TicketAttachment(ticket, null, "k", "t", 1L));
        assertThrows(NullPointerException.class, () ->
                new TicketAttachment(ticket, "a", null, "t", 1L));
        assertThrows(NullPointerException.class, () ->
                new TicketAttachment(ticket, "a", "k", null, 1L));
        assertThrows(NullPointerException.class, () ->
                new TicketAttachment(ticket, "a", "k", "t", null));
    }

    private TicketAttachment attachment() {
        return new TicketAttachment(
                ticket,
                "report.pdf",
                "tickets/1/attachments/2",
                "application/pdf",
                2048L
        );
    }
}
