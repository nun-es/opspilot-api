package com.opspilot.exception;

public class TenantNotFoundException extends RuntimeException {
    public TenantNotFoundException() {
        super("Tenant not found");
    }
}
