package com.opspilot.repository;

import com.opspilot.enums.RoleName;
import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.model.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
class RoleRepositoryTest extends PostgresIntegrationTest {

    @Autowired
    private RoleRepository roleRepository;

    @Test
    void shouldFindRoleByName() {
        // Act
        Optional<Role> role =
                roleRepository.findByName(RoleName.ADMIN);

        // Assert
        assertTrue(role.isPresent());
        assertEquals(RoleName.ADMIN, role.get().getName());
    }
}