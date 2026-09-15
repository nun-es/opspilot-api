package com.opspilot.model;

import com.opspilot.exception.TenantMismatchException;

public interface TenantScoped {
    Tenant getTenant();

    default void validateSameTenant(TenantScoped resource) {
        if (resource == null) {
            return;
        }

        if (!getTenant().getId().equals(resource.getTenant().getId())) {
            throw new TenantMismatchException();
        }
    }
}
