package com.opspilot.exception;

public class InvalidProfilePasswordException extends RuntimeException {
    public InvalidProfilePasswordException(String message) {
        super(message);
    }
}
