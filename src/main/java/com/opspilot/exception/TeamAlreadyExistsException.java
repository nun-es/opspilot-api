package com.opspilot.exception;

public class TeamAlreadyExistsException extends RuntimeException {
    public TeamAlreadyExistsException() {
        super("A team with this name already exists.");
    }
}
