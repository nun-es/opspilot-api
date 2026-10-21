package com.opspilot.service;

import com.opspilot.dto.response.MeResponse;
import com.opspilot.dto.request.LoginRequest;
import com.opspilot.enums.UserStatus;
import com.opspilot.exception.InvalidProfilePasswordException;
import com.opspilot.exception.UserNotFoundException;
import com.opspilot.mapper.AuthMapper;
import com.opspilot.security.AuthenticationUser;
import com.opspilot.security.jwt.JwtService;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import com.opspilot.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProfileServiceTest {
    @Mock UserRepository repository;
    @Mock AuthMapper mapper;
    private ProfileService service;
    private BCryptPasswordEncoder encoder;
    private UUID userId;
    private UUID tenantId;
    private User user;

    @BeforeEach
    void setUp() {
        encoder = new BCryptPasswordEncoder();
        service = new ProfileService(repository, mapper, encoder);
        userId = UUID.randomUUID();
        tenantId = UUID.randomUUID();
        user = new User(new Tenant("Org", "org"), "Ana", "ana@example.com", encoder.encode("old-password"), UserStatus.ACTIVE);
        ReflectionTestUtils.setField(user, "id", userId);
    }

    @Test
    void updatesOnlyNameAndReturnsSafeDto() {
        when(repository.findByIdAndTenantId(userId, tenantId)).thenReturn(Optional.of(user));
        MeResponse response = mock(MeResponse.class);
        when(mapper.toMeResponse(user)).thenReturn(response);
        String originalHash = user.getPasswordHash();

        assertSame(response, service.updateName(userId, tenantId, "  Novo Nome  "));
        assertEquals("Novo Nome", user.getName());
        assertEquals("ana@example.com", user.getEmail());
        assertEquals(UserStatus.ACTIVE, user.getStatus());
        assertEquals(originalHash, user.getPasswordHash());
        assertNotNull(user.getUpdatedAt());
        verify(repository).saveAndFlush(user);
    }

    @Test
    void rejectsAbsentUserAndOtherTenant() {
        when(repository.findByIdAndTenantId(userId, tenantId)).thenReturn(Optional.empty());
        assertThrows(UserNotFoundException.class, () -> service.updateName(userId, tenantId, "Ana"));
        assertThrows(UserNotFoundException.class, () -> service.changePassword(userId, tenantId, "old-password", "new-password"));
        verify(repository, never()).saveAndFlush(any());
        verify(repository, never()).findById(any());
    }

    @Test
    void rejectsWrongCurrentPasswordAndReusedPassword() {
        when(repository.findByIdAndTenantId(userId, tenantId)).thenReturn(Optional.of(user));
        assertThrows(InvalidProfilePasswordException.class,
                () -> service.changePassword(userId, tenantId, "wrong-password", "new-password"));
        assertThrows(InvalidProfilePasswordException.class,
                () -> service.changePassword(userId, tenantId, "old-password", "old-password"));
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsInvalidNewPasswordBeforeLookingUpUser() {
        assertThrows(InvalidProfilePasswordException.class,
                () -> service.changePassword(userId, tenantId, "old-password", "short"));
        verifyNoInteractions(repository);
    }

    @Test
    void persistsNewHashThatAuthenticatesOnlyNewPassword() {
        when(repository.findByIdAndTenantId(userId, tenantId)).thenReturn(Optional.of(user));
        service.changePassword(userId, tenantId, "old-password", "new-password");
        assertTrue(encoder.matches("new-password", user.getPasswordHash()));
        assertFalse(encoder.matches("old-password", user.getPasswordHash()));
        assertNotEquals("new-password", user.getPasswordHash());
        assertNotNull(user.getUpdatedAt());
        verify(repository).saveAndFlush(user);
    }

    @Test
    void oldLoginFailsAndNewLoginWorksAfterPasswordChange() {
        when(repository.findByIdAndTenantId(userId, tenantId)).thenReturn(Optional.of(user));
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(
                username -> new AuthenticationUser(user, java.util.List.of(new SimpleGrantedAuthority("ROLE_AGENT"))));
        provider.setPasswordEncoder(encoder);
        JwtService jwtService = mock(JwtService.class);
        AuthService authService = new AuthService(new ProviderManager(provider), repository, jwtService, mapper);

        service.changePassword(userId, tenantId, "old-password", "new-password");

        assertThrows(BadCredentialsException.class,
                () -> authService.login(new LoginRequest("ana@example.com", "old-password")));
        when(jwtService.generateToken(any())).thenReturn("new-token");
        assertEquals("new-token", authService.login(new LoginRequest("ana@example.com", "new-password")).token());
    }
}
