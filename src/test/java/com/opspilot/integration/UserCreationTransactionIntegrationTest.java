package com.opspilot.integration;

import com.opspilot.exception.InvalidInvitationException;
import com.opspilot.enums.UserStatus;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import com.opspilot.model.UserInvitation;
import com.opspilot.repository.TenantRepository;
import com.opspilot.repository.UserInvitationRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.service.UserInvitationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "spring.mail.username=test@opspilot.com",
        "spring.mail.password=test-password"
})
@Testcontainers
class UserCreationTransactionIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private UserInvitationService invitationService;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private TenantRepository tenantRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private UserInvitationRepository invitationRepository;

    @Test
    void shouldPersistAccountActivationAndRejectTokenReuse() throws Exception {
        String plainToken = "known-activation-token";
        Tenant tenant = tenantRepository.saveAndFlush(new Tenant("Activation Tenant", "activation-tenant"));
        User user = userRepository.saveAndFlush(new User(
                tenant,
                "Invited User",
                "activation@opspilot.com",
                UserStatus.INVITED
        ));
        invitationRepository.saveAndFlush(new UserInvitation(
                user,
                sha256(plainToken),
                Instant.now().plusSeconds(3600)
        ));

        invitationService.activateAccount(plainToken, "strong-password");

        User activated = userRepository.findById(user.getId()).orElseThrow();
        UserInvitation usedInvitation = invitationRepository.findByTokenHash(sha256(plainToken)).orElseThrow();
        assertEquals(UserStatus.ACTIVE, activated.getStatus());
        assertTrue(passwordEncoder.matches("strong-password", activated.getPasswordHash()));
        assertNotNull(usedInvitation.getUsedAt());

        InvalidInvitationException exception = assertThrows(
                InvalidInvitationException.class,
                () -> invitationService.activateAccount(plainToken, "different-password")
        );
        assertEquals("Invitation already used", exception.getMessage());
        assertTrue(passwordEncoder.matches(
                "strong-password",
                userRepository.findById(user.getId()).orElseThrow().getPasswordHash()
        ));
    }

    private String sha256(String token) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256")
                .digest(token.getBytes(StandardCharsets.UTF_8));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
    }
}
