package com.opspilot.exception;

public class TicketAiAnalysisNotFoundException extends RuntimeException {
    public TicketAiAnalysisNotFoundException() {
        super("Ticket Ai Analysis not found");
    }
}
