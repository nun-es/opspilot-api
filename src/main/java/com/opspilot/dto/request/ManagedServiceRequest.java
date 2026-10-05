package com.opspilot.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ManagedServiceRequest(
        @NotBlank
        @Size(max = 150)
        @Schema(description = "Managed service name", example = "Payments API")
        String name,

        @Size(max = 500)
        @Schema(description = "Managed service description", example = "Payment processing and reconciliation")
        String description
) {
}
