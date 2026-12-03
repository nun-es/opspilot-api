package com.opspilot.dto.response;

import com.opspilot.enums.AttachmentStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

public record TicketAttachmentResponse(
        UUID id,
        String originalFilename,
        String contentType,
        Long sizeBytes,
        AttachmentStatus status,
        OffsetDateTime createdAt
) {}