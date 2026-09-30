package com.opspilot.service;

import com.opspilot.dto.request.LoginRequest;
import com.opspilot.dto.response.LoginResponse;
import com.opspilot.mapper.AuthMapper;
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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private AuthenticationManager authenticationManager;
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
}
