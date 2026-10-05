package com.opspilot.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @Schema(description = "User email address", example = "admin@opspilot.com")
        @NotBlank
        @Email
        String email,

        @Schema(description = "User password", example = "strong-password")
        @NotBlank
        String password
) {
}
