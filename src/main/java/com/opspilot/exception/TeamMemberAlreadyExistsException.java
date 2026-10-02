package com.opspilot.exception;

public class TeamMemberAlreadyExistsException extends RuntimeException {
    public TeamMemberAlreadyExistsException() {
        super("A team member with this user already exists.");
    }
}
