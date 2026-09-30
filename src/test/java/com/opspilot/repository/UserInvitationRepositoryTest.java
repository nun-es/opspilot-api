package com.opspilot.repository;

import com.opspilot.enums.UserStatus;
import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import com.opspilot.model.UserInvitation;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@Testcontainers
class UserInvitationRepositoryTest extends PostgresIntegrationTest {

    @Autowired
    private UserInvitationRepository invitationRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private TenantRepository tenantRepository;
    @Autowired
    private EntityManager entityManager;

    @Test
    void shouldPersistInvitationAndFindItByTokenHash() {
        User user = persistInvitedUser();
        UserInvitation invitation = new UserInvitation(
                user,
                "sha-256-token-hash",
                Instant.now().plusSeconds(3600)
        );

        invitationRepository.saveAndFlush(invitation);
        entityManager.clear();

        UserInvitation found = invitationRepository.findByTokenHash("sha-256-token-hash").orElseThrow();
        assertEquals(invitation.getId(), found.getId());
        assertEquals(user.getId(), found.getUser().getId());
        assertFalse(found.isUsed());
    }

    @Test
    void shouldEnforceUniqueTokenHashConstraint() {
        User user = persistInvitedUser();
        invitationRepository.saveAndFlush(new UserInvitation(
                user, "duplicate-hash", Instant.now().plusSeconds(3600)
        ));

        assertThrows(DataIntegrityViolationException.class, () -> invitationRepository.saveAndFlush(
                new UserInvitation(user, "duplicate-hash", Instant.now().plusSeconds(7200))
        ));
    }

    @Test
    void shouldDeleteInvitationsWhenUserIsDeleted() {
        User user = persistInvitedUser();
        invitationRepository.saveAndFlush(new UserInvitation(
                user, "cascade-hash", Instant.now().plusSeconds(3600)
        ));

        entityManager.clear();
        userRepository.deleteById(user.getId());
        userRepository.flush();
        entityManager.clear();

        assertEquals(0, invitationRepository.count());
    }

    private User persistInvitedUser() {
        Tenant tenant = tenantRepository.saveAndFlush(new Tenant("OpsPilot", "opspilot"));
        return userRepository.saveAndFlush(new User(
                tenant,
                "Invited User",
                "invited@opspilot.com",
                UserStatus.INVITED
        ));
    }
}
