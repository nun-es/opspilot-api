package com.opspilot.repository;

import com.opspilot.enums.UserStatus;
import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@Testcontainers
class UserRepositoryTest extends PostgresIntegrationTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TenantRepository tenantRepository;

    @Test
    void shouldFindUserByTenantAndEmailIgnoringCase() {
        Tenant tenant = new Tenant(
                "Nunes Tecnologia",
                "nunes-tecnologia"
        );

        tenantRepository.save(tenant);

        User user = new User(
                tenant,
                "Igor Nunes",
                "igor@email.com",
                "hashed-password",
                UserStatus.ACTIVE
        );

        userRepository.save(user);

        // Act
        boolean exists = userRepository
                .existsByTenantAndEmailIgnoreCase(
                        tenant,
                        "IGOR@EMAIL.COM"
                );

        // Assert
        assertTrue(exists);
    }
}
