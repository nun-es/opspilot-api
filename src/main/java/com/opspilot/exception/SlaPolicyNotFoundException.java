package com.opspilot.exception;

public class SlaPolicyNotFoundException extends RuntimeException {

    public SlaPolicyNotFoundException() {
        super("SLA Policy not found");
    }
}
