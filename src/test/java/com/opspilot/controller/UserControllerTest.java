package com.opspilot.controller;

import com.opspilot.config.SecurityConfig;
import com.opspilot.dto.request.UserRequest;
import com.opspilot.dto.response.UserResponse;
import com.opspilot.enums.RoleName;
import com.opspilot.enums.UserStatus;
import com.opspilot.mapper.UserMapper;
import com.opspilot.model.User;
import com.opspilot.model.Role;
import com.opspilot.model.Tenant;
import com.opspilot.repository.OutboxEventRepository;
import com.opspilot.repository.RoleRepository;
import com.opspilot.repository.TenantRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.repository.UserRoleRepository;
import com.opspilot.service.UserInvitationService;
import com.opspilot.service.UserService;
import com.opspilot.service.ProfileService;
import com.opspilot.exception.InvalidProfilePasswordException;
import com.opspilot.exception.UserNotFoundException;
import com.opspilot.dto.response.MeResponse;
import com.opspilot.dto.response.TenantResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Optional;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(UserController.class)
@Import({SecurityConfig.class, UserService.class})
class UserControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private UserRepository userRepository;
    @MockitoBean
    private UserMapper userMapper;
    @MockitoBean
    private RoleRepository roleRepository;
    @MockitoBean
    private TenantRepository tenantRepository;
    @MockitoBean
    private UserRoleRepository userRoleRepository;
    @MockitoBean
    private OutboxEventRepository outboxEventRepository;
    @MockitoBean
    private UserInvitationService invitationService;
    @MockitoBean
    private UserDetailsService userDetailsService;
    @MockitoBean
    private JwtDecoder jwtDecoder;
    @MockitoBean
    private ProfileService profileService;

    @Test
    void shouldUpdateOnlyOwnNameForEveryAuthenticatedRole() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        MeResponse response = new MeResponse("Novo Nome", "user@example.com", UserStatus.ACTIVE,
                new TenantResponse(tenantId, "Org", "org", Instant.now(), Instant.now()));
        when(profileService.updateName(userId, tenantId, "Novo Nome")).thenReturn(response);
        for (String role : List.of("ADMIN", "MANAGER", "AGENT", "CUSTOMER")) {
            mockMvc.perform(patch("/api/v1/users/me")
                            .with(jwt().jwt(token -> token.subject(userId.toString()).claim("tenantId", tenantId.toString()))
                                    .authorities(new SimpleGrantedAuthority("ROLE_" + role)))
                            .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Novo Nome\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name").value("Novo Nome"))
                    .andExpect(jsonPath("$.passwordHash").doesNotExist());
        }
        verify(profileService, times(4)).updateName(userId, tenantId, "Novo Nome");
    }

    @Test
    void shouldRejectMissingAuthenticationInvalidNameAndExtraFields() throws Exception {
        mockMvc.perform(patch("/api/v1/users/me").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Ana\"}")).andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/api/v1/users/me").with(profileJwt()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\" \"}")).andExpect(status().isBadRequest());
        mockMvc.perform(patch("/api/v1/users/me").with(profileJwt()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Ana\",\"role\":\"ADMIN\",\"email\":\"other@example.com\",\"status\":\"ACTIVE\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(profileService);
    }

    @Test
    void shouldChangePasswordAndReturnNoContent() throws Exception {
        mockMvc.perform(post("/api/v1/users/me/change-password").with(profileJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"old-password\",\"newPassword\":\"new-password\"}"))
                .andExpect(status().isNoContent());
        verify(profileService).changePassword(any(UUID.class), any(UUID.class), eq("old-password"), eq("new-password"));
    }

    @Test
    void shouldReturnNotFoundWhenJwtIdentityIsAbsentFromTenant() throws Exception {
        doThrow(new UserNotFoundException()).when(profileService).updateName(any(), any(), eq("Ana"));
        mockMvc.perform(patch("/api/v1/users/me").with(profileJwt()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Ana\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldReturnBadRequestForIncorrectCurrentPassword() throws Exception {
        doThrow(new InvalidProfilePasswordException("Current password is incorrect"))
                .when(profileService).changePassword(any(), any(), any(), any());
        mockMvc.perform(post("/api/v1/users/me/change-password").with(profileJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"wrong-password\",\"newPassword\":\"new-password\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PASSWORD_CHANGE"))
                .andExpect(jsonPath("$.currentPassword").doesNotExist());
    }

    @Test
    void shouldRejectInvalidAndUnauthenticatedPasswordRequests() throws Exception {
        String body = "{\"currentPassword\":\"old\",\"newPassword\":\"short\"}";
        mockMvc.perform(post("/api/v1/users/me/change-password").contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/users/me/change-password").with(profileJwt())
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        verifyNoInteractions(profileService);
    }

    private org.springframework.test.web.servlet.request.RequestPostProcessor profileJwt() {
        return jwt().jwt(token -> token.subject(UUID.randomUUID().toString())
                .claim("tenantId", UUID.randomUUID().toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }

    @Test
    void shouldCreateUserInTenantClaimWhenCallerIsAdmin() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UserRequest request = validRequest();
        UserResponse response = new UserResponse(
                userId, request.name(), request.email(), UserStatus.INVITED, Instant.now(), Instant.now()
        );
        Tenant tenant = mock(Tenant.class);
        when(tenant.getId()).thenReturn(tenantId);
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(roleRepository.findByName(RoleName.AGENT)).thenReturn(Optional.of(mock(Role.class)));
        when(userRepository.save(any())).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", userId);
            return saved;
        });
        when(invitationService.createInvitation(any())).thenReturn("token");
        when(userMapper.toResponse(any())).thenReturn(response);

        mockMvc.perform(post("/api/v1/users")
                        .with(jwt()
                                .jwt(token -> token.claim("tenantId", tenantId.toString()))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(userId.toString()))
                .andExpect(jsonPath("$.status").value("INVITED"));

        verify(tenantRepository).findById(tenantId);
        verify(outboxEventRepository).save(any());
    }

    @Test
    void shouldReturnForbiddenWhenCallerDoesNotHaveAdminRole() throws Exception {
        mockMvc.perform(post("/api/v1/users")
                        .with(jwt()
                                .jwt(token -> token.claim("tenantId", UUID.randomUUID().toString()))
                                .authorities(new SimpleGrantedAuthority("ROLE_AGENT")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest())))
                .andExpect(status().isForbidden());

        verifyNoInteractions(tenantRepository, userRepository, invitationService, outboxEventRepository);
    }

    @Test
    void shouldReturnUnauthorizedWithoutBearerAuthentication() throws Exception {
        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldRejectInvalidPayloadBeforeCreatingUser() throws Exception {
        UserRequest invalid = new UserRequest("", "invalid-email", null);

        mockMvc.perform(post("/api/v1/users")
                        .with(jwt()
                                .jwt(token -> token.claim("tenantId", UUID.randomUUID().toString()))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(tenantRepository, userRepository, invitationService, outboxEventRepository);
    }

    @Test
    void shouldListOnlyUsersFromTenantClaimWhenCallerIsAdmin() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UserResponse response = new UserResponse(
                UUID.randomUUID(), "Tenant User", "user@tenant.com", UserStatus.ACTIVE, Instant.now(), Instant.now()
        );
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(mock(Tenant.class)));
        when(userRepository.findAllByTenantIdOrderByNameAsc(tenantId)).thenReturn(List.of(mock(com.opspilot.model.User.class)));
        when(userMapper.toResponseList(anyList())).thenReturn(List.of(response));

        mockMvc.perform(get("/api/v1/users")
                        .with(jwt()
                                .jwt(token -> token.claim("tenantId", tenantId.toString()))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Tenant User"))
                .andExpect(jsonPath("$[0].email").value("user@tenant.com"))
                .andExpect(jsonPath("$[0].passwordHash").doesNotExist());

        verify(userRepository).findAllByTenantIdOrderByNameAsc(tenantId);
    }

    @Test
    void shouldForbidUserListingForNonAdminRoles() throws Exception {
        mockMvc.perform(get("/api/v1/users")
                        .with(jwt()
                                .jwt(token -> token.claim("tenantId", UUID.randomUUID().toString()))
                                .authorities(new SimpleGrantedAuthority("ROLE_MANAGER"))))
                .andExpect(status().isForbidden());

        verify(userRepository, never()).findAllByTenantIdOrderByNameAsc(any());
    }

    private UserRequest validRequest() {
        return new UserRequest("Invited User", "invited@opspilot.com", RoleName.AGENT);
    }
}
