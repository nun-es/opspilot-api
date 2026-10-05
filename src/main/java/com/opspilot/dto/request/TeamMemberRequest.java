package com.opspilot.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record TeamMemberRequest(
        @Schema(description = "User identifier", example = "2c71bb2d-17b8-4d14-a055-83fbfce9c821")
        @NotNull
        UUID userId,
        @Schema(description = "Legacy optional field; the team from the path is used",
                example = "169ff36d-57d7-4385-a496-80f5426a9c44", deprecated = true)
        UUID teamId
) {
}
