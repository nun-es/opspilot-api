package com.opspilot.dto.request;

import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateTicketRequest(
        @NotBlank
        @Size(max = 200)
        @Schema(description = "Ticket title", example = "Error processing payment")
        String title,

        @NotBlank
        @Schema(description = "Detailed description", example = "Payment returns error 500")
        String description,

        @NotNull
        @Schema(description = "Ticket type", example = "INCIDENT")
        TicketType type,

        @NotNull
        @Schema(description = "Ticket priority", example = "HIGH")
        TicketPriority priority,

        @NotNull
        @Schema(
                description = "Managed service identifier",
                example = "3fa85f64-5717-4562-b3fc-2c963f66afa6"
        )
        UUID managedServiceId,

        @Schema(
                description = "Team initially responsible for the ticket",
                example = "8d8f24c0-51bd-4f9e-9393-366bd1ab9814"
        )
        UUID teamId
) {
}
