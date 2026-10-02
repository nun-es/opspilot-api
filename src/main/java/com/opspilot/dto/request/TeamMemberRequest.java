package com.opspilot.dto.request;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record TeamMemberRequest(
        @NotNull
        UUID userId,
        UUID teamId
) {
}
