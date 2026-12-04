package com.opspilot.exception;

public class TicketAttachmentNotFoundException extends RuntimeException {

    public TicketAttachmentNotFoundException() {
        super("Ticket attachment not found");
    }
}
