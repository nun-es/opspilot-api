package com.opspilot.dto.request;

import com.opspilot.enums.RoleName;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UserRequest(
        @Schema(description = "User name", example = "John Smith")
        @NotBlank
        @Size(max = 150)
        String name,

        @Schema(description = "Email address that will receive the invitation", example = "john@acme.com")
        @NotBlank
        @Email
        @Size(max = 255)
        String email,

        @Schema(description = "User role", example = "AGENT")
        @NotNull
        RoleName roleName
) {
}
