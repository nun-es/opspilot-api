package com.opspilot.exception;

public class TeamMemberNotFoundException extends RuntimeException {
    public TeamMemberNotFoundException() {
        super("A team member not found.");
    }
}
