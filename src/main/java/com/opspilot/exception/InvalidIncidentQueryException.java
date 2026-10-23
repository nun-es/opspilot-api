package com.opspilot.exception;
public class InvalidIncidentQueryException extends RuntimeException {
    public InvalidIncidentQueryException() { super("Invalid incident pagination or sort parameter"); }
}
