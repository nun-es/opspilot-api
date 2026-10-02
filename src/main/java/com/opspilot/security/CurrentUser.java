package com.opspilot.security;

import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class CurrentUser {

    private CurrentUser() {
    }

    public static UUID getUserId(Jwt jwt) {
        return UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );
    }

    public static UUID getTenantId(Jwt jwt) {
        return UUID.fromString(
                Objects.requireNonNull(
                        jwt.getClaimAsString("tenantId")
                )
        );
    }

    public static List<String> getRoles(Jwt jwt) {
        List<String> roles = jwt.getClaimAsStringList("roles");

        return roles != null
                ? roles
                : List.of();
    }
}
