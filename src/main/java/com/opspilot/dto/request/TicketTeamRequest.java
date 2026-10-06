package com.opspilot.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record TicketTeamRequest(
        @NotNull
        @Schema(
                description = "Team assigned to the ticket",
                example = "8d8f24c0-51bd-4f9e-9393-366bd1ab9814"
        )
        UUID teamId
) {
}
