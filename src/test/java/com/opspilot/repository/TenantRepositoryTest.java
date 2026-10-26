package com.opspilot.repository;

import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.model.Tenant;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@Testcontainers
class TenantRepositoryTest extends PostgresIntegrationTest {
    @Autowired TenantRepository tenantRepository;
    @Autowired EntityManager entityManager;

    @Test
    void shouldPersistOnlyNameAndUpdateTimestamp() {
        Tenant tenant = tenantRepository.saveAndFlush(new Tenant("Original", "immutable-slug"));
        var id = tenant.getId();
        entityManager.clear();

        Tenant persisted = tenantRepository.findById(id).orElseThrow();
        Instant createdAt = persisted.getCreatedAt();
        Instant previousUpdate = persisted.getUpdatedAt();
        String slug = persisted.getSlug();
        persisted.rename("Updated company");
        tenantRepository.saveAndFlush(persisted);
        entityManager.clear();

        Tenant reloaded = tenantRepository.findById(id).orElseThrow();
        assertEquals("Updated company", reloaded.getName());
        assertEquals(slug, reloaded.getSlug());
        assertEquals(createdAt, reloaded.getCreatedAt());
        assertTrue(reloaded.getUpdatedAt().isAfter(previousUpdate));
    }
}
