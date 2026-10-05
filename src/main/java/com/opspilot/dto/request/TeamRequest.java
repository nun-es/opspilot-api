package com.opspilot.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TeamRequest(
        @Schema(description = "Team name", example = "Platform")
        @NotBlank
        @Size(max = 100)
        String name,

        @Schema(description = "Team description", example = "Platform operations and reliability")
        @Size(max = 500)
        String description
) {
}
