package com.opspilot.dto.request;

import jakarta.validation.constraints.AssertTrue;

public record ChangePasswordRequest(
        String currentPassword,
        String newPassword
) {
    @AssertTrue(message = "Current password is required")
    public boolean isCurrentPasswordPresent() {
        return currentPassword != null && !currentPassword.isBlank();
    }

    @AssertTrue(message = "New password must have at least 8 characters")
    public boolean isNewPasswordLongEnough() {
        return newPassword != null && newPassword.length() >= 8;
    }

    @Override
    public String toString() {
        return "ChangePasswordRequest[currentPassword=[REDACTED], newPassword=[REDACTED]]";
    }
}
