package com.opspilot.dto.ai;

import java.util.UUID;

public record SimilarTicketContext(
        UUID ticketId,
        String title,
        String description,
        String resolutionDescription,
        double similarity
) {
}
