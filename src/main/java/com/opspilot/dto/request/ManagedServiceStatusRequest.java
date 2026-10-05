package com.opspilot.dto.request;

import com.opspilot.enums.ServiceStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record ManagedServiceStatusRequest(
        @NotNull
        @Schema(description = "New managed service status", example = "MAINTENANCE")
        ServiceStatus status
) {
}
