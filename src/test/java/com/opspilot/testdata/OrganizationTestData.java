package com.opspilot.testdata;

import com.opspilot.dto.request.CreateOrganizationRequest;
import com.opspilot.dto.response.CreateOrganizationResponse;
import com.opspilot.dto.response.TenantResponse;
import com.opspilot.dto.response.UserResponse;
import com.opspilot.enums.UserStatus;

import java.time.Instant;
import java.util.UUID;

public class OrganizationTestData {
    private OrganizationTestData() {
    }

    public static CreateOrganizationRequest validRequest() {
        return new CreateOrganizationRequest(
                "Nunes Tecnologia",
                "Igor Nunes",
                "igor@email.com",
                "senha123"
        );
    }

    public static CreateOrganizationResponse validResponse() {
        TenantResponse tenant = new TenantResponse(
                UUID.randomUUID(),
                "Nunes Tecnologia",
                "nunes-tecnologia",
                Instant.now(),
                Instant.now()
        );

        UserResponse admin = new UserResponse(
                UUID.randomUUID(),
                "Igor Nunes",
                "igor@email.com",
                UserStatus.ACTIVE,
                Instant.now(),
                Instant.now()
        );

        return new CreateOrganizationResponse(
                tenant,
                admin
        );
    }

}
