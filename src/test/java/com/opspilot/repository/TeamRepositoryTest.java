package com.opspilot.repository;

import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.model.Team;
import com.opspilot.model.Tenant;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@Testcontainers
class TeamRepositoryTest extends PostgresIntegrationTest {

    @Autowired
    private TeamRepository teamRepository;
    @Autowired
    private TenantRepository tenantRepository;
    @Autowired
    private EntityManager entityManager;

    @Test
    void shouldScopeDerivedQueriesByTenant() {
        Tenant tenantA = tenantRepository.saveAndFlush(new Tenant("Tenant A", "tenant-a"));
        Tenant tenantB = tenantRepository.saveAndFlush(new Tenant("Tenant B", "tenant-b"));
        Team teamA = teamRepository.saveAndFlush(new Team(tenantA, "Platform", "A"));
        Team teamB = teamRepository.saveAndFlush(new Team(tenantB, "Platform", "B"));
        entityManager.clear();

        List<Team> tenantATeams = teamRepository.findAllByTenantId(tenantA.getId());

        assertEquals(1, tenantATeams.size());
        assertEquals(teamA.getId(), tenantATeams.getFirst().getId());
        assertTrue(teamRepository.findByIdAndTenantId(teamA.getId(), tenantA.getId()).isPresent());
        assertTrue(teamRepository.findByIdAndTenantId(teamA.getId(), tenantB.getId()).isEmpty());
        assertTrue(teamRepository.existsByNameAndTenantId("Platform", tenantA.getId()));
        assertEquals(teamB.getId(), teamRepository.findAllByTenantId(tenantB.getId()).getFirst().getId());
    }

    @Test
    void shouldAllowSameTeamNameInDifferentTenants() {
        Tenant tenantA = tenantRepository.saveAndFlush(new Tenant("Tenant A", "tenant-a"));
        Tenant tenantB = tenantRepository.saveAndFlush(new Tenant("Tenant B", "tenant-b"));

        assertDoesNotThrow(() -> {
            teamRepository.saveAndFlush(new Team(tenantA, "Platform", null));
            teamRepository.saveAndFlush(new Team(tenantB, "Platform", null));
        });
    }

    @Test
    void shouldEnforceUniqueTeamNameInsideTenant() {
        Tenant tenant = tenantRepository.saveAndFlush(new Tenant("Tenant", "tenant"));
        teamRepository.saveAndFlush(new Team(tenant, "Platform", null));

        assertThrows(DataIntegrityViolationException.class,
                () -> teamRepository.saveAndFlush(new Team(tenant, "Platform", "Duplicate")));
    }

    @Test
    void shouldDetectDuplicateNameOnlyOnAnotherTeamDuringUpdate() {
        Tenant tenant = tenantRepository.saveAndFlush(new Tenant("Tenant", "tenant"));
        Team platform = teamRepository.saveAndFlush(new Team(tenant, "Platform", null));
        Team sre = teamRepository.saveAndFlush(new Team(tenant, "SRE", null));

        assertFalse(teamRepository.existsByNameAndTenantIdAndIdNot(
                "Platform", tenant.getId(), platform.getId()
        ));
        assertTrue(teamRepository.existsByNameAndTenantIdAndIdNot(
                "SRE", tenant.getId(), platform.getId()
        ));
        assertFalse(teamRepository.existsByNameAndTenantIdAndIdNot(
                "SRE", UUID.randomUUID(), platform.getId()
        ));
        assertNotEquals(platform.getId(), sre.getId());
    }
}
