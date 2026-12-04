package com.opspilot.dto.response;

import com.opspilot.enums.AttachmentStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.UUID;

public record TicketAttachmentResponse(
        @Schema(description = "Attachment identifier")
        UUID id,

        @Schema(description = "Original file name", example = "error-screenshot.png")
        String originalFilename,

        @Schema(description = "File MIME type", example = "image/png")
        String contentType,

        @Schema(description = "File size in bytes", example = "204800")
        Long sizeBytes,

        @Schema(description = "Attachment lifecycle status", example = "UPLOADED")
        AttachmentStatus status,

        @Schema(description = "Attachment creation timestamp")
        OffsetDateTime createdAt
) {
}
