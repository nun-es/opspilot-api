package com.opspilot.exception;

public class IncidentNotFoundException extends RuntimeException {
    public IncidentNotFoundException() { super("Incident not found"); }
}
