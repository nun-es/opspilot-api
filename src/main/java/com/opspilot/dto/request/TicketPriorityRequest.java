package com.opspilot.dto.request;

import com.opspilot.enums.TicketPriority;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record TicketPriorityRequest(
        @NotNull
        @Schema(description = "New ticket priority", example = "CRITICAL")
        TicketPriority priority
) {
}
