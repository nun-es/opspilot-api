package com.opspilot.dto.response;

import com.opspilot.enums.UserStatus;

import java.time.Instant;
import java.util.UUID;

public record UserResponse(
        UUID id,
        String name,
        String email,
        UserStatus status,
        Instant createdAt,
        Instant updatedAt
) {
}
