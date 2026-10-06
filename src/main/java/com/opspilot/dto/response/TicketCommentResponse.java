package com.opspilot.dto.response;

import java.time.Instant;
import java.util.UUID;

public record TicketCommentResponse(
        UUID id,
        UUID authorId,
        String authorName,
        String content,
        boolean internal,
        Instant createdAt,
        Instant updatedAt
) {
}
