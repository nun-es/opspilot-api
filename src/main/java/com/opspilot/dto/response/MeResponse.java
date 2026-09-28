package com.opspilot.dto.response;

import com.opspilot.enums.UserStatus;

public record MeResponse(
        String name,
        String email,
        UserStatus status,
        TenantResponse tenant
) {
}
