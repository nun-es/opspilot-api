package com.opspilot.exception;

public class ManagedServiceAlreadyExistsException extends RuntimeException {
    public ManagedServiceAlreadyExistsException() {
        super("Managed Service already exist with this name");
    }
}
