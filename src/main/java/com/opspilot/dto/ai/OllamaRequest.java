package com.opspilot.dto.ai;

public record OllamaRequest(
        String model,
        String prompt,
        String format,
        boolean stream
) {
}
