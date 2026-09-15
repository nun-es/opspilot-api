package com.opspilot.dto.response;

public record CreateOrganizationResponse(
        TenantResponse organization,
        UserResponse admin
) {
}
