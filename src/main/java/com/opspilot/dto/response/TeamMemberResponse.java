package com.opspilot.dto.response;

import java.time.Instant;
import java.util.UUID;

public record TeamMemberResponse(
        UUID id,
        UUID userId,
        String userName,
        String userEmail,
        Instant createdAt
) {
}
