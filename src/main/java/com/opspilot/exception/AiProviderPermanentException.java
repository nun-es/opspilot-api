package com.opspilot.exception;

public class AiProviderPermanentException extends RuntimeException {

    public AiProviderPermanentException(String message) {
        super(message);
    }

    public AiProviderPermanentException(String message, Throwable cause) {
        super(message, cause);
    }
}
