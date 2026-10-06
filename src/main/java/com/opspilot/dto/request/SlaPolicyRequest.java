package com.opspilot.dto.request;

import com.opspilot.enums.TicketPriority;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record SlaPolicyRequest(
        @NotNull
        @Schema(
                description = "Managed service identifier",
                example = "3fa85f64-5717-4562-b3fc-2c963f66afa6"
        )
        UUID managedServiceId,

        @NotBlank
        @Size(max = 100)
        @Schema(description = "SLA policy name", example = "Critical incidents")
        String name,

        @NotNull
        @Schema(description = "Ticket priority covered by the policy", example = "CRITICAL")
        TicketPriority priority,

        @Positive
        @Schema(description = "Maximum time for first response, in minutes", example = "15")
        int firstResponseMinutes,

        @Positive
        @Schema(description = "Maximum time for resolution, in minutes", example = "240")
        int resolutionMinutes
) {
}
