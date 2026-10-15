package com.opspilot.controller;

import com.opspilot.config.SecurityConfig;
import com.opspilot.dto.request.ActivateAccountRequest;
import com.opspilot.dto.request.LoginRequest;
import com.opspilot.dto.response.LoginResponse;
import com.opspilot.dto.response.MeResponse;
import com.opspilot.dto.response.TenantResponse;
import com.opspilot.enums.UserStatus;
import com.opspilot.exception.InvalidInvitationException;
import com.opspilot.exception.UserNotFoundException;
import com.opspilot.service.AuthService;
import com.opspilot.service.UserInvitationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.UUID;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@Import(SecurityConfig.class)
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private AuthService authService;
    @MockitoBean
    private UserInvitationService invitationService;
    @MockitoBean
    private UserDetailsService userDetailsService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldAllowAnonymousLoginAndReturnToken() throws Exception {
        LoginRequest request = new LoginRequest("user@opspilot.com", "password");
        when(authService.login(request)).thenReturn(new LoginResponse("signed-jwt"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("signed-jwt"));
    }

    @Test
    void shouldDescribeInvalidCredentialsWithoutReturningInternalError() throws Exception {
        LoginRequest request = new LoginRequest("user@opspilot.com", "wrong-password");
        when(authService.login(request)).thenThrow(
                new BadCredentialsException("Bad credentials")
        );

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Authentication failed"))
                .andExpect(jsonPath("$.detail").value("Email or password is invalid"))
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void shouldRejectInvalidLoginPayloadBeforeCallingService() throws Exception {
        LoginRequest request = new LoginRequest("not-an-email", "");

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(authService);
    }

    @Test
    void shouldAllowAnonymousAccountActivation() throws Exception {
        ActivateAccountRequest request = new ActivateAccountRequest("invitation-token", "strong-password");

        mockMvc.perform(post("/api/v1/auth/activate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNoContent());

        verify(invitationService).activateAccount(request.token(), request.password());
    }

    @Test
    void shouldDescribeExpiredInvitationWithoutReturningInternalError() throws Exception {
        ActivateAccountRequest request = new ActivateAccountRequest(
                "expired-token",
                "strong-password"
        );
        doThrow(new InvalidInvitationException("Invitation expired"))
                .when(invitationService)
                .activateAccount(request.token(), request.password());

        mockMvc.perform(post("/api/v1/auth/activate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid invitation"))
                .andExpect(jsonPath("$.detail").value("Invitation expired"))
                .andExpect(jsonPath("$.code").value("INVALID_INVITATION"));
    }

    @Test
    void shouldRejectBlankTokenAndShortPassword() throws Exception {
        ActivateAccountRequest request = new ActivateAccountRequest("", "short");

        mockMvc.perform(post("/api/v1/auth/activate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(invitationService);
    }

    @Test
    void shouldRequireAuthenticationForCurrentUser() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Authentication required"))
                .andExpect(jsonPath("$.detail").value(
                        "Authentication is required or the access token is invalid"
                ))
                .andExpect(jsonPath("$.instance").value("/api/v1/auth/me"))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        verifyNoInteractions(authService);
    }

    @Test
    void shouldReturnCurrentUserFromJwtClaims() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        MeResponse response = new MeResponse(
                "Admin",
                "admin@opspilot.com",
                UserStatus.ACTIVE,
                new TenantResponse(tenantId, "OpsPilot", "opspilot", Instant.now(), Instant.now())
        );
        when(jwtDecoder.decode("signed-jwt")).thenReturn(jwt(userId, tenantId));
        when(authService.me(userId, tenantId)).thenReturn(response);

        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer signed-jwt"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Admin"))
                .andExpect(jsonPath("$.email").value("admin@opspilot.com"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.tenant.id").value(tenantId.toString()));

        verify(authService).me(userId, tenantId);
    }

    @Test
    void shouldReturnNotFoundWhenJwtUserIsAbsentFromTenant() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        when(jwtDecoder.decode("signed-jwt")).thenReturn(jwt(userId, tenantId));
        when(authService.me(userId, tenantId)).thenThrow(new UserNotFoundException());

        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer signed-jwt"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Resource not found"))
                .andExpect(jsonPath("$.detail").value("User not found"))
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        verify(authService).me(userId, tenantId);
    }

    private Jwt jwt(UUID userId, UUID tenantId) {
        Instant now = Instant.now();
        return Jwt.withTokenValue("signed-jwt")
                .header("alg", "RS256")
                .subject(userId.toString())
                .claim("tenantId", tenantId.toString())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .build();
    }
}
