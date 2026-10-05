package com.opspilot.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ActivateAccountRequest(
        @Schema(description = "Token received in the invitation", example = "Wm1SxK9kTz7nYp4qVb2cFg")
        @NotBlank String token,
        @Schema(description = "New password with at least 8 characters", example = "strong-password")
        @NotBlank @Size(min = 8) String password
) {
}
