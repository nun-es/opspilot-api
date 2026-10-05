package com.opspilot.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

public record LoginResponse(
        @Schema(description = "JWT used by the Bearer authentication scheme", example = "eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiJhZG1pbkBvcHNwaWxvdC5jb20ifQ.signature")
        String token
) {
}
