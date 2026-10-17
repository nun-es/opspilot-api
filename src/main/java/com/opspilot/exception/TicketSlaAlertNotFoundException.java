package com.opspilot.exception;

public class TicketSlaAlertNotFoundException extends RuntimeException {
    public TicketSlaAlertNotFoundException() {
        super("Ticket SLA alert not found");
    }
}
