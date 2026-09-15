package com.opspilot.exception;

public class TenantMismatchException extends RuntimeException {
    public TenantMismatchException() {
        super("Resources must belong to the same tenant");
    }
    public TenantMismatchException(String message) {
        super(message);
    }
}
