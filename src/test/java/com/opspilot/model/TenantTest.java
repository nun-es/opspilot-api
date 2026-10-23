package com.opspilot.model;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TenantTest {
    @Test
    void shouldRenameAndUpdateTimestampWithoutChangingIdentifiers() {
        Tenant tenant = new Tenant("Original", "fixed-slug");
        UUID id = UUID.randomUUID();
        Instant original = Instant.parse("2025-01-01T00:00:00Z");
        ReflectionTestUtils.setField(tenant, "id", id);
        ReflectionTestUtils.setField(tenant, "createdAt", original);
        ReflectionTestUtils.setField(tenant, "updatedAt", original);

        tenant.rename("  New name  ");
        ReflectionTestUtils.invokeMethod(tenant, "preUpdate");

        assertEquals("New name", tenant.getName());
        assertEquals("fixed-slug", tenant.getSlug());
        assertEquals(id, tenant.getId());
        assertEquals(original, tenant.getCreatedAt());
        assertTrue(tenant.getUpdatedAt().isAfter(original));
        assertThrows(IllegalArgumentException.class, () -> tenant.rename("   "));
        assertThrows(IllegalArgumentException.class, () -> tenant.rename("x".repeat(151)));
    }
}
