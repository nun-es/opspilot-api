package com.opspilot.exception;

public class SlaPolicyAlreadyExistsException extends RuntimeException {

    public SlaPolicyAlreadyExistsException() {
        super("An SLA policy already exists for this managed service and priority");
    }
}
