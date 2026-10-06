package com.opspilot.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record TicketCommentRequest(
        @NotBlank
        @Schema(
                description = "Comment content",
                example = "We identified the cause and are working on a fix."
        )
        String content,

        @Schema(
                description = "Whether the comment is visible only to the support team",
                example = "false"
        )
        boolean internal
) {
}
