package com.opspilot.service;

import com.opspilot.exception.InvalidInvitationException;
import com.opspilot.model.User;
import com.opspilot.model.UserInvitation;
import com.opspilot.repository.UserInvitationRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;

@Service
public class UserInvitationService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserInvitationRepository userInvitationRepository;
    private final PasswordEncoder passwordEncoder;

    public UserInvitationService(UserInvitationRepository userInvitationRepository, PasswordEncoder passwordEncoder) {
        this.userInvitationRepository = userInvitationRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public String createInvitation(User user) {
        String token = generateToken();
        String tokenHash = hashToken(token);

        UserInvitation invitation = new UserInvitation(user, tokenHash, Instant.now().plus(24, ChronoUnit.HOURS));

        userInvitationRepository.save(invitation);

        return token;
    }

    @Transactional
    public void activateAccount(String token, String password) {
        String tokenHash = hashToken(token);

        UserInvitation invitation = userInvitationRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new InvalidInvitationException(
                        "Invalid invitation token"
                ));

        if (invitation.isUsed()) {
            throw new InvalidInvitationException("Invitation already used");
        }

        if (invitation.isExpired()) {
            throw new InvalidInvitationException("Invitation expired");
        }

        User user = invitation.getUser();

        String passwordHash = passwordEncoder.encode(password);

        user.activate(passwordHash);

        invitation.markAsUsed();
    }

    private String generateToken() {
        byte[] bytes = new byte[32];

        SECURE_RANDOM.nextBytes(bytes);

        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(bytes);
    }

    private String hashToken(String token) {
        try {
            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            byte[] hash = digest.digest(
                    token.getBytes(StandardCharsets.UTF_8)
            );

            return Base64.getUrlEncoder()
                    .withoutPadding()
                    .encodeToString(hash);

        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(
                    "SHA-256 algorithm not available",
                    e
            );
        }
    }
}
