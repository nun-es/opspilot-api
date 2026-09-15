package com.opspilot.dto.request;

import com.opspilot.enums.TicketPriority;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record SlaPolicyRequest(
        @NotBlank
        @Size(max = 100)
        String name,

        @NotNull
        TicketPriority priority,

        @Positive
        int firstResponseMinutes,

        @Positive
        int resolutionMinutes
) {
}
