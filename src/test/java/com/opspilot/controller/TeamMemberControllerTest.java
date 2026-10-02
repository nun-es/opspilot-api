package com.opspilot.controller;

import com.opspilot.config.SecurityConfig;
import com.opspilot.dto.request.TeamMemberRequest;
import com.opspilot.dto.response.TeamMemberResponse;
import com.opspilot.mapper.TeamMemberMapper;
import com.opspilot.model.Team;
import com.opspilot.model.TeamMember;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import com.opspilot.repository.TeamMemberRepository;
import com.opspilot.repository.TeamRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.service.TeamMemberService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.opspilot.enums.UserStatus.ACTIVE;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TeamMemberController.class)
@Import({SecurityConfig.class, TeamMemberService.class})
class TeamMemberControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private TeamMemberRepository teamMemberRepository;
    @MockitoBean
    private UserRepository userRepository;
    @MockitoBean
    private TeamRepository teamRepository;
    @MockitoBean
    private TeamMemberMapper teamMemberMapper;
    @MockitoBean
    private UserDetailsService userDetailsService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "MANAGER"})
    void shouldAddMemberForAuthorizedRolesUsingTenantClaim(String role) throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Tenant tenant = tenant(tenantId);
        Team team = team(teamId, tenant);
        User user = user(userId, tenant);
        TeamMemberResponse response = response(userId);
        when(userRepository.findByIdAndTenantId(userId, tenantId)).thenReturn(Optional.of(user));
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.of(team));
        when(teamMemberRepository.existsByTeamIdAndUserId(teamId, userId)).thenReturn(false);
        when(teamMemberRepository.save(any(TeamMember.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(teamMemberMapper.toResponse(any(TeamMember.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/teams/{teamId}/members", teamId)
                        .with(authenticatedJwt(tenantId, role))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TeamMemberRequest(userId, null))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.userName").value("User"))
                .andExpect(jsonPath("$.userEmail").value("user@example.com"));

        verify(userRepository).findByIdAndTenantId(userId, tenantId);
        verify(teamRepository).findByIdAndTenantId(teamId, tenantId);
    }

    @Test
    void shouldListMembersFromTeamInsideJwtTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        List<TeamMember> members = List.of(mock(TeamMember.class));
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.of(mock(Team.class)));
        when(teamMemberRepository.findAllByTeamId(teamId)).thenReturn(members);
        when(teamMemberMapper.toResponseList(members)).thenReturn(List.of(response(UUID.randomUUID())));

        mockMvc.perform(get("/api/v1/teams/{teamId}/members", teamId)
                        .with(authenticatedJwt(tenantId, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].userName").value("User"));

        verify(teamRepository).findByIdAndTenantId(teamId, tenantId);
    }

    @Test
    void shouldRemoveMember() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        TeamMember member = mock(TeamMember.class);
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.of(mock(Team.class)));
        when(teamMemberRepository.findByTeamIdAndUserId(teamId, userId)).thenReturn(Optional.of(member));

        mockMvc.perform(delete("/api/v1/teams/{teamId}/members/{userId}", teamId, userId)
                        .with(authenticatedJwt(tenantId, "MANAGER")))
                .andExpect(status().isNoContent());

        verify(teamMemberRepository).delete(member);
    }

    @Test
    void shouldReturnConflictWhenAddingSameUserTwice() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Tenant tenant = tenant(tenantId);
        when(userRepository.findByIdAndTenantId(userId, tenantId)).thenReturn(Optional.of(user(userId, tenant)));
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.of(team(teamId, tenant)));
        when(teamMemberRepository.existsByTeamIdAndUserId(teamId, userId)).thenReturn(true);

        mockMvc.perform(post("/api/v1/teams/{teamId}/members", teamId)
                        .with(authenticatedJwt(tenantId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TeamMemberRequest(userId, null))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("A team member with this user already exists."));
    }

    @Test
    void shouldReturnNotFoundWhenUserDoesNotExistInJwtTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(userRepository.findByIdAndTenantId(userId, tenantId)).thenReturn(Optional.empty());

        mockMvc.perform(post("/api/v1/teams/{teamId}/members", UUID.randomUUID())
                        .with(authenticatedJwt(tenantId, "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TeamMemberRequest(userId, null))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("User not found"));
    }

    @Test
    void shouldReturnNotFoundWhenTeamDoesNotExistInJwtTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/teams/{teamId}/members", teamId)
                        .with(authenticatedJwt(tenantId, "ADMIN")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Team not found"));
    }

    @Test
    void shouldReturnNotFoundWhenRemovingMissingAssociation() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.of(mock(Team.class)));
        when(teamMemberRepository.findByTeamIdAndUserId(teamId, userId)).thenReturn(Optional.empty());

        mockMvc.perform(delete("/api/v1/teams/{teamId}/members/{userId}", teamId, userId)
                        .with(authenticatedJwt(tenantId, "ADMIN")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("A team member not found."));
    }

    @Test
    void shouldRejectMissingUserIdBeforeServiceWork() throws Exception {
        UUID tenantId = UUID.randomUUID();

        mockMvc.perform(post("/api/v1/teams/{teamId}/members", UUID.randomUUID())
                        .with(authenticatedJwt(tenantId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(userRepository, teamRepository, teamMemberRepository, teamMemberMapper);
    }

    @Test
    void shouldRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/teams/{teamId}/members", UUID.randomUUID()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldForbidRoleWithoutTeamPermissionForWriteAndRead() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();

        mockMvc.perform(post("/api/v1/teams/{teamId}/members", teamId)
                        .with(authenticatedJwt(tenantId, "AGENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TeamMemberRequest(UUID.randomUUID(), null))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/teams/{teamId}/members", teamId)
                        .with(authenticatedJwt(tenantId, "CUSTOMER")))
                .andExpect(status().isForbidden());

        verifyNoInteractions(userRepository, teamRepository, teamMemberRepository, teamMemberMapper);
    }

    private org.springframework.test.web.servlet.request.RequestPostProcessor authenticatedJwt(
            UUID tenantId,
            String role
    ) {
        return jwt()
                .jwt(token -> token.claim("tenantId", tenantId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private Tenant tenant(UUID id) {
        Tenant tenant = new Tenant("Tenant", "tenant-" + id);
        ReflectionTestUtils.setField(tenant, "id", id);
        return tenant;
    }

    private Team team(UUID id, Tenant tenant) {
        Team team = new Team(tenant, "Platform", null);
        ReflectionTestUtils.setField(team, "id", id);
        return team;
    }

    private User user(UUID id, Tenant tenant) {
        User user = new User(tenant, "User", "user@example.com", "hash", ACTIVE);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    private TeamMemberResponse response(UUID userId) {
        return new TeamMemberResponse(
                UUID.randomUUID(), userId, "User", "user@example.com", Instant.now()
        );
    }
}
