package com.opspilot.controller;

import com.opspilot.config.SecurityConfig;
import com.opspilot.dto.request.UserRequest;
import com.opspilot.dto.response.UserResponse;
import com.opspilot.enums.RoleName;
import com.opspilot.enums.UserStatus;
import com.opspilot.mapper.UserMapper;
import com.opspilot.messaging.producer.UserInvitationProducer;
import com.opspilot.model.Role;
import com.opspilot.model.Tenant;
import com.opspilot.repository.RoleRepository;
import com.opspilot.repository.TenantRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.repository.UserRoleRepository;
import com.opspilot.service.UserInvitationService;
import com.opspilot.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.jwt.JwtDecoder;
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
    private UserInvitationProducer invitationProducer;
    @MockitoBean
    private UserInvitationService invitationService;
    @MockitoBean
    private UserDetailsService userDetailsService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldCreateUserInTenantClaimWhenCallerIsAdmin() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UserRequest request = validRequest();
        UserResponse response = new UserResponse(
                userId, request.name(), request.email(), UserStatus.INVITED, Instant.now(), Instant.now()
        );
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(mock(Tenant.class)));
        when(roleRepository.findByName(RoleName.AGENT)).thenReturn(Optional.of(mock(Role.class)));
        when(userRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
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
        verify(invitationProducer).publish(any());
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

        verifyNoInteractions(tenantRepository, userRepository, invitationService, invitationProducer);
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

        verifyNoInteractions(tenantRepository, userRepository, invitationService, invitationProducer);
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
