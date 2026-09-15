package com.opspilot.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateOrganizationRequest(

        @NotBlank
        @Size(max = 150)
        String organizationName,

        @NotBlank
        @Size(max = 150)
        String adminName,

        @NotBlank
        @Email
        @Size(max = 255)
        String adminEmail,

        @NotBlank
        @Size(min = 8, max = 100)
        String adminPassword) {
}
