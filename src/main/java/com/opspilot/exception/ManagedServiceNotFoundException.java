package com.opspilot.exception;

public class ManagedServiceNotFoundException extends RuntimeException {
    public ManagedServiceNotFoundException() {
        super("Managed Service not found");
    }
}
