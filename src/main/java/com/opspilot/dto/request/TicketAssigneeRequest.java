package com.opspilot.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record TicketAssigneeRequest(
        @NotNull
        @Schema(
                description = "User assigned to the ticket",
                example = "3fa85f64-5717-4562-b3fc-2c963f66afa6"
        )
        UUID userId
) {
}
