package com.opspilot.exception;

public class AiProviderTransientException extends RuntimeException {

    public AiProviderTransientException(String message, Throwable cause) {
        super(message, cause);
    }
}
