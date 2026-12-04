package com.opspilot.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

public record FeaturesResponse(
        @Schema(
                description = "Whether ticket attachments are available. "
                        + "False when S3 storage is disabled in this deployment",
                example = "true"
        )
        boolean ticketAttachmentsEnabled
) {
}
