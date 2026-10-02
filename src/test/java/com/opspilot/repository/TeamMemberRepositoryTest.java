package com.opspilot.repository;

import com.opspilot.enums.UserStatus;
import com.opspilot.exception.TenantMismatchException;
import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.model.Team;
import com.opspilot.model.TeamMember;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@Testcontainers
class TeamMemberRepositoryTest extends PostgresIntegrationTest {

    @Autowired
    private TeamMemberRepository teamMemberRepository;
    @Autowired
    private TeamRepository teamRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private TenantRepository tenantRepository;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldPersistAndResolveMembershipQueries() {
        Tenant tenant = persistTenant("Tenant", "tenant");
        Team team = persistTeam(tenant, "Platform");
        User user = persistUser(tenant, "user@tenant.com");
        TeamMember member = teamMemberRepository.saveAndFlush(new TeamMember(team, user));
        entityManager.clear();

        List<TeamMember> found = teamMemberRepository.findAllByTeamId(team.getId());

        assertEquals(1, found.size());
        assertEquals(member.getId(), found.getFirst().getId());
        assertEquals(user.getId(), found.getFirst().getUser().getId());
        assertTrue(teamMemberRepository.existsByTeamIdAndUserId(team.getId(), user.getId()));
        assertEquals(member.getId(), teamMemberRepository
                .findByTeamIdAndUserId(team.getId(), user.getId())
                .orElseThrow()
                .getId());
    }

    @Test
    void shouldIsolateMemberListsByTeamAndTenant() {
        Tenant tenantA = persistTenant("Tenant A", "tenant-a");
        Tenant tenantB = persistTenant("Tenant B", "tenant-b");
        Team teamA = persistTeam(tenantA, "Platform");
        Team teamB = persistTeam(tenantB, "Platform");
        User userA = persistUser(tenantA, "user@a.com");
        User userB = persistUser(tenantB, "user@b.com");
        teamMemberRepository.saveAndFlush(new TeamMember(teamA, userA));
        teamMemberRepository.saveAndFlush(new TeamMember(teamB, userB));
        entityManager.clear();

        List<TeamMember> membersA = teamMemberRepository.findAllByTeamId(teamA.getId());

        assertEquals(1, membersA.size());
        assertEquals(userA.getId(), membersA.getFirst().getUser().getId());
        assertFalse(teamMemberRepository.existsByTeamIdAndUserId(teamA.getId(), userB.getId()));
        assertTrue(teamMemberRepository.findByTeamIdAndUserId(teamB.getId(), userA.getId()).isEmpty());
    }

    @Test
    void shouldEnforceOneMembershipPerTeamAndUser() {
        Tenant tenant = persistTenant("Tenant", "tenant");
        Team team = persistTeam(tenant, "Platform");
        User user = persistUser(tenant, "user@tenant.com");
        teamMemberRepository.saveAndFlush(new TeamMember(team, user));

        assertThrows(DataIntegrityViolationException.class,
                () -> teamMemberRepository.saveAndFlush(new TeamMember(team, user)));
    }

    @Test
    void shouldEnforceTenantConsistencyAtDatabaseBoundary() {
        Tenant tenantA = persistTenant("Tenant A", "tenant-a");
        Tenant tenantB = persistTenant("Tenant B", "tenant-b");
        Team teamA = persistTeam(tenantA, "Platform");
        User userB = persistUser(tenantB, "user@b.com");

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update("""
                        INSERT INTO team_members (id, tenant_id, team_id, user_id, created_at)
                        VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP)
                        """,
                UUID.randomUUID(), tenantB.getId(), teamA.getId(), userB.getId()));
    }

    @Test
    void shouldRejectCrossTenantMembershipAtDomainBoundary() {
        Tenant tenantA = persistTenant("Tenant A", "tenant-a");
        Tenant tenantB = persistTenant("Tenant B", "tenant-b");
        Team teamA = persistTeam(tenantA, "Platform");
        User userB = persistUser(tenantB, "user@b.com");

        assertThrows(TenantMismatchException.class, () -> new TeamMember(teamA, userB));
    }

    @Test
    void shouldReturnEmptyForMissingAssociation() {
        assertTrue(teamMemberRepository
                .findByTeamIdAndUserId(UUID.randomUUID(), UUID.randomUUID())
                .isEmpty());
    }

    private Tenant persistTenant(String name, String slug) {
        return tenantRepository.saveAndFlush(new Tenant(name, slug));
    }

    private Team persistTeam(Tenant tenant, String name) {
        return teamRepository.saveAndFlush(new Team(tenant, name, null));
    }

    private User persistUser(Tenant tenant, String email) {
        return userRepository.saveAndFlush(new User(
                tenant, "User", email, "hash", UserStatus.ACTIVE
        ));
    }
}
