package com.opspilot.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record ResolveTicketRequest(
        @NotBlank
        @Schema(
                description = "Description of the solution applied to the ticket",
                example = "Restarted the payment worker and confirmed transaction processing"
        )
        String resolutionDescription
) {
}
