package com.opspilot.exception;

public class InvalidTicketStateException extends IllegalStateException {

    public InvalidTicketStateException(String message) {
        super(message);
    }
}
