package com.opspilot.service;

import com.opspilot.dto.response.MeResponse;
import com.opspilot.exception.InvalidProfilePasswordException;
import com.opspilot.exception.UserNotFoundException;
import com.opspilot.mapper.AuthMapper;
import com.opspilot.model.User;
import com.opspilot.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class ProfileService {
    private final UserRepository userRepository;
    private final AuthMapper authMapper;
    private final PasswordEncoder passwordEncoder;

    public ProfileService(UserRepository userRepository, AuthMapper authMapper, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.authMapper = authMapper;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public MeResponse updateName(UUID userId, UUID tenantId, String name) {
        User user = findUser(userId, tenantId);
        user.rename(name.trim());
        userRepository.saveAndFlush(user);
        return authMapper.toMeResponse(user);
    }

    @Transactional
    public void changePassword(UUID userId, UUID tenantId, String currentPassword, String newPassword) {
        if (currentPassword == null || currentPassword.isBlank()) {
            throw new InvalidProfilePasswordException("Current password is required");
        }
        if (newPassword == null || newPassword.length() < 8) {
            throw new InvalidProfilePasswordException("New password must have at least 8 characters");
        }
        User user = findUser(userId, tenantId);
        if (user.getPasswordHash() == null || !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new InvalidProfilePasswordException("Current password is incorrect");
        }
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new InvalidProfilePasswordException("New password must be different from the current password");
        }
        user.changePasswordHash(passwordEncoder.encode(newPassword));
        userRepository.saveAndFlush(user);
    }

    private User findUser(UUID userId, UUID tenantId) {
        return userRepository.findByIdAndTenantId(userId, tenantId).orElseThrow(UserNotFoundException::new);
    }
}
