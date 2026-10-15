package com.opspilot.service;

import com.opspilot.dto.request.LoginRequest;
import com.opspilot.dto.response.LoginResponse;
import com.opspilot.dto.response.MeResponse;
import com.opspilot.dto.response.TenantResponse;
import com.opspilot.enums.UserStatus;
import com.opspilot.exception.UserNotFoundException;
import com.opspilot.mapper.AuthMapper;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import com.opspilot.repository.UserRepository;
import com.opspilot.security.jwt.JwtService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private AuthenticationManager authenticationManager;
    @Mock
    private UserRepository userRepository;
    @Mock
    private JwtService jwtService;
    @Mock
    private AuthMapper authMapper;
    @Mock
    private Authentication authenticated;

    @InjectMocks
    private AuthService authService;

    @Test
    void shouldAuthenticateCredentialsAndReturnGeneratedJwt() {
        LoginRequest request = new LoginRequest("user@opspilot.com", "password");
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenReturn(authenticated);
        when(jwtService.generateToken(authenticated)).thenReturn("signed-jwt");

        LoginResponse response = authService.login(request);

        assertEquals("signed-jwt", response.token());
        verify(authenticationManager).authenticate(argThat(candidate ->
                candidate.getName().equals(request.email())
                        && candidate.getCredentials().equals(request.password())
                        && !candidate.isAuthenticated()
        ));
    }

    @Test
    void shouldPropagateBadCredentialsWithoutGeneratingToken() {
        LoginRequest request = new LoginRequest("user@opspilot.com", "wrong-password");
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenThrow(new BadCredentialsException("Bad credentials"));

        assertThrows(BadCredentialsException.class, () -> authService.login(request));

        verifyNoInteractions(jwtService);
    }

    @Test
    void shouldFindCurrentUserWithinJwtTenantAndMapResponse() {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = new Tenant("OpsPilot", "opspilot");
        ReflectionTestUtils.setField(tenant, "id", tenantId);
        User user = new User(tenant, "Admin", "admin@opspilot.com", "hash", UserStatus.ACTIVE);
        ReflectionTestUtils.setField(user, "id", userId);
        MeResponse mapped = new MeResponse(
                "Admin", "admin@opspilot.com", UserStatus.ACTIVE,
                new TenantResponse(tenantId, "OpsPilot", "opspilot", Instant.now(), Instant.now())
        );
        when(userRepository.findByIdAndTenantId(userId, tenantId)).thenReturn(Optional.of(user));
        when(authMapper.toMeResponse(user)).thenReturn(mapped);

        MeResponse response = authService.me(userId, tenantId);

        assertSame(mapped, response);
        verify(userRepository).findByIdAndTenantId(userId, tenantId);
        verify(authMapper).toMeResponse(user);
    }

    @Test
    void shouldRejectCurrentUserOutsideJwtTenant() {
        UUID userId = UUID.randomUUID();
        UUID otherTenantId = UUID.randomUUID();
        when(userRepository.findByIdAndTenantId(userId, otherTenantId)).thenReturn(Optional.empty());

        UserNotFoundException exception = assertThrows(
                UserNotFoundException.class,
                () -> authService.me(userId, otherTenantId)
        );

        assertEquals("User not found", exception.getMessage());
        verify(userRepository).findByIdAndTenantId(userId, otherTenantId);
        verifyNoInteractions(authMapper);
    }
}
