package com.opspilot.exception;

public class TicketAiAnalysisInProgressException extends RuntimeException {

    public TicketAiAnalysisInProgressException() {
        super("Ticket AI analysis is already in progress");
    }
}
