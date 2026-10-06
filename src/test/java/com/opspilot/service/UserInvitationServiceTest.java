package com.opspilot.service;

import com.opspilot.enums.UserStatus;
import com.opspilot.exception.InvalidInvitationException;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import com.opspilot.model.UserInvitation;
import com.opspilot.repository.UserInvitationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserInvitationServiceTest {

    @Mock
    private UserInvitationRepository invitationRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private UserInvitationService invitationService;

    @Test
    void shouldCreateInvitationWithRandomUrlSafeTokenAndPersistOnlyItsHash() throws Exception {
        User user = invitedUser();
        Instant before = Instant.now();

        String token = invitationService.createInvitation(user);

        Instant after = Instant.now();
        ArgumentCaptor<UserInvitation> captor = ArgumentCaptor.forClass(UserInvitation.class);
        verify(invitationRepository).save(captor.capture());
        UserInvitation invitation = captor.getValue();

        assertEquals(43, token.length());
        assertTrue(token.matches("[A-Za-z0-9_-]+"));
        assertSame(user, invitation.getUser());
        assertNotEquals(token, invitation.getTokenHash());
        assertEquals(sha256(token), invitation.getTokenHash());
        assertFalse(invitation.isUsed());
        assertFalse(invitation.isExpired());
        assertTrue(!invitation.getExpiresAt().isBefore(before.plus(Duration.ofHours(24)))
                && !invitation.getExpiresAt().isAfter(after.plus(Duration.ofHours(24))));
    }

    @Test
    void shouldGenerateDifferentTokensForDifferentInvitations() {
        String first = invitationService.createInvitation(invitedUser());
        String second = invitationService.createInvitation(invitedUser());

        assertNotEquals(first, second);
    }

    @Test
    void shouldActivateUserAndConsumeInvitationExactlyOnce() throws Exception {
        User user = invitedUser();
        UserInvitation invitation = invitationFor(user, "valid-token", Instant.now().plusSeconds(60));
        when(invitationRepository.findByTokenHash(sha256("valid-token")))
                .thenReturn(Optional.of(invitation));
        when(passwordEncoder.encode("strong-password"))
                .thenReturn("encoded-password");

        invitationService.activateAccount("valid-token", "strong-password");

        assertEquals(UserStatus.ACTIVE, user.getStatus());
        assertEquals("encoded-password", user.getPasswordHash());
        assertTrue(invitation.isUsed());
        assertNotNull(invitation.getUsedAt());
        verify(passwordEncoder).encode("strong-password");
    }

    @Test
    void shouldRejectInvalidTokenWithoutEncodingPassword() throws Exception {
        when(invitationRepository.findByTokenHash(sha256("invalid-token")))
                .thenReturn(Optional.empty());

        InvalidInvitationException exception = assertThrows(
                InvalidInvitationException.class,
                () -> invitationService.activateAccount("invalid-token", "strong-password")
        );

        assertEquals("Invalid invitation token", exception.getMessage());
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void shouldRejectExpiredInvitationWithoutChangingUser() throws Exception {
        User user = invitedUser();
        UserInvitation invitation = invitationFor(user, "expired-token", Instant.now().minusSeconds(1));
        when(invitationRepository.findByTokenHash(sha256("expired-token")))
                .thenReturn(Optional.of(invitation));

        InvalidInvitationException exception = assertThrows(
                InvalidInvitationException.class,
                () -> invitationService.activateAccount("expired-token", "strong-password")
        );

        assertEquals("Invitation expired", exception.getMessage());
        assertEquals(UserStatus.INVITED, user.getStatus());
        assertNull(user.getPasswordHash());
        assertFalse(invitation.isUsed());
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void shouldRejectInvitationThatWasAlreadyUsed() throws Exception {
        User user = invitedUser();
        UserInvitation invitation = invitationFor(user, "used-token", Instant.now().plusSeconds(60));
        invitation.markAsUsed();
        when(invitationRepository.findByTokenHash(sha256("used-token")))
                .thenReturn(Optional.of(invitation));

        InvalidInvitationException exception = assertThrows(
                InvalidInvitationException.class,
                () -> invitationService.activateAccount("used-token", "another-password")
        );

        assertEquals("Invitation already used", exception.getMessage());
        assertEquals(UserStatus.INVITED, user.getStatus());
        assertNull(user.getPasswordHash());
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void shouldPropagatePersistenceFailureWhenCreatingInvitation() {
        when(invitationRepository.save(any(UserInvitation.class)))
                .thenThrow(new IllegalStateException("database unavailable"));

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> invitationService.createInvitation(invitedUser())
        );

        assertEquals("database unavailable", exception.getMessage());
    }

    private User invitedUser() {
        return new User(
                new Tenant("OpsPilot", "opspilot"),
                "Invited User",
                "invited@opspilot.com",
                UserStatus.INVITED
        );
    }

    private UserInvitation invitationFor(User user, String token, Instant expiresAt) throws Exception {
        UserInvitation invitation = new UserInvitation(user, sha256(token), expiresAt);
        ReflectionTestUtils.setField(invitation, "createdAt", Instant.now());
        return invitation;
    }

    private String sha256(String token) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256")
                .digest(token.getBytes(StandardCharsets.UTF_8));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
    }
}
