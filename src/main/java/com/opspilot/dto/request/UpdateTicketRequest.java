package com.opspilot.dto.request;

import com.opspilot.enums.TicketType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateTicketRequest(
        @NotBlank
        @Size(max = 200)
        @Schema(description = "Ticket title", example = "Error processing card payment")
        String title,

        @NotBlank
        @Schema(description = "Detailed description", example = "Card payment returns error 500")
        String description,

        @NotNull
        @Schema(description = "Ticket type", example = "INCIDENT")
        TicketType type
) {
}
