package com.opspilot.repository;

import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.model.Tenant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@Testcontainers
class TenantRepositoryTest extends PostgresIntegrationTest {

    @Autowired
    private TenantRepository tenantRepository;

    @Test
    void shouldReturnTrueWhenSlugExists() {
        // Arrange
        Tenant tenant = new Tenant(
                "Nunes Tecnologia",
                "nunes-tecnologia"
        );

        tenantRepository.save(tenant);

        // Act
        boolean exists =
                tenantRepository.existsBySlug("nunes-tecnologia");

        // Assert
        assertTrue(exists);
    }

    @Test
    void shouldReturnFalseWhenSlugDoesNotExist() {
        // Act
        boolean exists =
                tenantRepository.existsBySlug("empresa-inexistente");

        // Assert
        assertFalse(exists);
    }
}