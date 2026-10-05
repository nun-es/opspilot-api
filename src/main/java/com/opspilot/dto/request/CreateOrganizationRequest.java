package com.opspilot.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateOrganizationRequest(

        @Schema(description = "Organization name", example = "Acme Operations")
        @NotBlank
        @Size(max = 150)
        String organizationName,

        @Schema(description = "First administrator's name", example = "Alex Smith")
        @NotBlank
        @Size(max = 150)
        String adminName,

        @Schema(description = "First administrator's email address", example = "alex@acme.com")
        @NotBlank
        @Email
        @Size(max = 255)
        String adminEmail,

        @Schema(description = "Administrator's initial password", example = "strong-password")
        @NotBlank
        @Size(min = 8, max = 100)
        String adminPassword) {
}
