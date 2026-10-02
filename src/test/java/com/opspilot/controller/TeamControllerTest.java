package com.opspilot.controller;

import com.opspilot.config.SecurityConfig;
import com.opspilot.dto.request.TeamRequest;
import com.opspilot.dto.response.TeamResponse;
import com.opspilot.mapper.TeamMapper;
import com.opspilot.model.Team;
import com.opspilot.model.Tenant;
import com.opspilot.repository.TeamRepository;
import com.opspilot.repository.TenantRepository;
import com.opspilot.service.TeamService;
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
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TeamController.class)
@Import({SecurityConfig.class, TeamService.class})
class TeamControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private TeamRepository teamRepository;
    @MockitoBean
    private TenantRepository tenantRepository;
    @MockitoBean
    private TeamMapper teamMapper;
    @MockitoBean
    private UserDetailsService userDetailsService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "MANAGER"})
    void shouldCreateTeamForAuthorizedRolesUsingTenantClaim(String role) throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        TeamRequest request = new TeamRequest("Platform", "Platform operations");
        TeamResponse response = response(teamId, request.name(), request.description());
        when(teamRepository.existsByNameAndTenantId(request.name(), tenantId)).thenReturn(false);
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(mock(Tenant.class)));
        when(teamRepository.save(any(Team.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(teamMapper.toResponse(any(Team.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/teams")
                        .with(authenticatedJwt(tenantId, role))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(teamId.toString()))
                .andExpect(jsonPath("$.name").value("Platform"))
                .andExpect(jsonPath("$.description").value("Platform operations"));

        verify(tenantRepository).findById(tenantId);
    }

    @Test
    void shouldListTeamsFromJwtTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        List<Team> teams = List.of(mock(Team.class));
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(mock(Tenant.class)));
        when(teamRepository.findAllByTenantId(tenantId)).thenReturn(teams);
        when(teamMapper.toResponseList(teams)).thenReturn(List.of(response(UUID.randomUUID(), "Platform", null)));

        mockMvc.perform(get("/api/v1/teams").with(authenticatedJwt(tenantId, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Platform"));

        verify(teamRepository).findAllByTenantId(tenantId);
    }

    @Test
    void shouldFindTeamByIdInsideJwtTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        Team team = mock(Team.class);
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.of(team));
        when(teamMapper.toResponse(team)).thenReturn(response(teamId, "Platform", null));

        mockMvc.perform(get("/api/v1/teams/{teamId}", teamId)
                        .with(authenticatedJwt(tenantId, "MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(teamId.toString()));

        verify(teamRepository).findByIdAndTenantId(teamId, tenantId);
    }

    @Test
    void shouldUpdateTeamAndReturnRepresentation() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        TeamRequest request = new TeamRequest("SRE", "Reliability");
        Team team = mock(Team.class);
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.of(team));
        when(teamRepository.existsByNameAndTenantIdAndIdNot(request.name(), tenantId, teamId)).thenReturn(false);
        when(teamMapper.toResponse(team)).thenReturn(response(teamId, request.name(), request.description()));

        mockMvc.perform(put("/api/v1/teams/{teamId}", teamId)
                        .with(authenticatedJwt(tenantId, "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("SRE"))
                .andExpect(jsonPath("$.description").value("Reliability"));

        verify(team).update("SRE", "Reliability");
    }

    @Test
    void shouldDeleteTeam() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        Team team = mock(Team.class);
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.of(team));

        mockMvc.perform(delete("/api/v1/teams/{teamId}", teamId)
                        .with(authenticatedJwt(tenantId, "ADMIN")))
                .andExpect(status().isNoContent());

        verify(teamRepository).delete(team);
    }

    @Test
    void shouldReturnConflictWhenCreatingDuplicateTeamName() throws Exception {
        UUID tenantId = UUID.randomUUID();
        TeamRequest request = new TeamRequest("Platform", null);
        when(teamRepository.existsByNameAndTenantId(request.name(), tenantId)).thenReturn(true);

        mockMvc.perform(post("/api/v1/teams")
                        .with(authenticatedJwt(tenantId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Resource already exists"))
                .andExpect(jsonPath("$.detail").value("A team with this name already exists."));
    }

    @Test
    void shouldReturnConflictWhenUpdatingToAnotherTeamName() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        TeamRequest request = new TeamRequest("Existing", null);
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.of(mock(Team.class)));
        when(teamRepository.existsByNameAndTenantIdAndIdNot(request.name(), tenantId, teamId)).thenReturn(true);

        mockMvc.perform(put("/api/v1/teams/{teamId}", teamId)
                        .with(authenticatedJwt(tenantId, "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict());
    }

    @Test
    void shouldReturnNotFoundForUnknownTeam() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/teams/{teamId}", teamId)
                        .with(authenticatedJwt(tenantId, "ADMIN")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Team not found"));
    }

    @Test
    void shouldReturnNotFoundForUnknownJwtTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/teams")
                        .with(authenticatedJwt(tenantId, "ADMIN")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Tenant not found"));

        verify(teamRepository, never()).findAllByTenantId(any());
    }

    @Test
    void shouldRejectInvalidCreateAndUpdatePayloadsBeforeServiceWork() throws Exception {
        UUID tenantId = UUID.randomUUID();
        TeamRequest invalid = new TeamRequest(" ", "x".repeat(501));

        mockMvc.perform(post("/api/v1/teams")
                        .with(authenticatedJwt(tenantId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/v1/teams/{teamId}", UUID.randomUUID())
                        .with(authenticatedJwt(tenantId, "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(tenantRepository, teamRepository, teamMapper);
    }

    @Test
    void shouldRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/teams"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldForbidRoleWithoutTeamPermissionForWriteAndRead() throws Exception {
        UUID tenantId = UUID.randomUUID();

        mockMvc.perform(post("/api/v1/teams")
                        .with(authenticatedJwt(tenantId, "AGENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TeamRequest("Platform", null))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/teams/{teamId}", UUID.randomUUID())
                        .with(authenticatedJwt(tenantId, "CUSTOMER")))
                .andExpect(status().isForbidden());

        verifyNoInteractions(tenantRepository, teamRepository, teamMapper);
    }

    private org.springframework.test.web.servlet.request.RequestPostProcessor authenticatedJwt(
            UUID tenantId,
            String role
    ) {
        return jwt()
                .jwt(token -> token.claim("tenantId", tenantId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private TeamResponse response(UUID id, String name, String description) {
        return new TeamResponse(id, name, description, Instant.now(), Instant.now());
    }
}
