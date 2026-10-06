package com.opspilot.dto.request;

import com.opspilot.enums.TicketStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record TicketStatusRequest(
        @NotNull
        @Schema(description = "New ticket status", example = "IN_PROGRESS")
        TicketStatus status
) {
}
