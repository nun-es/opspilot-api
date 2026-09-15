package com.opspilot.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ManagedServiceRequest(
        @NotBlank
        @Size(max = 150)
        String name,

        @Size(max = 500)
        String description
) {
}
