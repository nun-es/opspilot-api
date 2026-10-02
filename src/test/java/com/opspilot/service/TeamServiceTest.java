package com.opspilot.service;

import com.opspilot.dto.request.TeamRequest;
import com.opspilot.dto.response.TeamResponse;
import com.opspilot.exception.TeamAlreadyExistsException;
import com.opspilot.exception.TeamNotFoundException;
import com.opspilot.exception.TenantNotFoundException;
import com.opspilot.mapper.TeamMapper;
import com.opspilot.model.Team;
import com.opspilot.model.Tenant;
import com.opspilot.repository.TeamRepository;
import com.opspilot.repository.TenantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TeamServiceTest {

    @Mock
    private TeamRepository teamRepository;
    @Mock
    private TenantRepository tenantRepository;
    @Mock
    private TeamMapper teamMapper;

    private TeamService teamService;

    @BeforeEach
    void setUp() {
        teamService = new TeamService(teamRepository, tenantRepository, teamMapper);
    }

    @Test
    void shouldCreateTeamInsideAuthenticatedTenant() {
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = new Tenant("Tenant A", "tenant-a");
        TeamRequest request = new TeamRequest("Platform", "Platform operations");
        TeamResponse expected = response("Platform", "Platform operations");

        when(teamRepository.existsByNameAndTenantId(request.name(), tenantId)).thenReturn(false);
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(teamRepository.save(any(Team.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(teamMapper.toResponse(any(Team.class))).thenReturn(expected);

        TeamResponse actual = teamService.createTeam(request, tenantId);

        assertSame(expected, actual);
        ArgumentCaptor<Team> captor = ArgumentCaptor.forClass(Team.class);
        verify(teamRepository).save(captor.capture());
        assertSame(tenant, captor.getValue().getTenant());
        assertEquals("Platform", captor.getValue().getName());
        assertEquals("Platform operations", captor.getValue().getDescription());
    }

    @Test
    void shouldRejectDuplicateTeamNameWithoutWriting() {
        UUID tenantId = UUID.randomUUID();
        TeamRequest request = new TeamRequest("Platform", null);
        when(teamRepository.existsByNameAndTenantId(request.name(), tenantId)).thenReturn(true);

        assertThrows(TeamAlreadyExistsException.class, () -> teamService.createTeam(request, tenantId));

        verifyNoInteractions(tenantRepository, teamMapper);
        verify(teamRepository, never()).save(any());
    }

    @Test
    void shouldRejectCreationWhenTenantDoesNotExist() {
        UUID tenantId = UUID.randomUUID();
        TeamRequest request = new TeamRequest("Platform", null);
        when(teamRepository.existsByNameAndTenantId(request.name(), tenantId)).thenReturn(false);
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.empty());

        assertThrows(TenantNotFoundException.class, () -> teamService.createTeam(request, tenantId));

        verify(teamRepository, never()).save(any());
        verifyNoInteractions(teamMapper);
    }

    @Test
    void shouldListOnlyTeamsFromRequestedTenant() {
        UUID tenantId = UUID.randomUUID();
        List<Team> teams = List.of(mock(Team.class), mock(Team.class));
        List<TeamResponse> expected = List.of(response("A", null), response("B", null));
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(mock(Tenant.class)));
        when(teamRepository.findAllByTenantId(tenantId)).thenReturn(teams);
        when(teamMapper.toResponseList(teams)).thenReturn(expected);

        assertSame(expected, teamService.findAllTeamByTenant(tenantId));

        verify(teamRepository).findAllByTenantId(tenantId);
    }

    @Test
    void shouldRejectListingForUnknownTenant() {
        UUID tenantId = UUID.randomUUID();
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.empty());

        assertThrows(TenantNotFoundException.class, () -> teamService.findAllTeamByTenant(tenantId));

        verify(teamRepository, never()).findAllByTenantId(any());
        verifyNoInteractions(teamMapper);
    }

    @Test
    void shouldFindTeamByIdOnlyInsideRequestedTenant() {
        UUID teamId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        Team team = mock(Team.class);
        TeamResponse expected = response("Platform", null);
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.of(team));
        when(teamMapper.toResponse(team)).thenReturn(expected);

        assertSame(expected, teamService.findTeamById(teamId, tenantId));
    }

    @Test
    void shouldHideTeamThatDoesNotBelongToRequestedTenant() {
        UUID teamId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.empty());

        assertThrows(TeamNotFoundException.class, () -> teamService.findTeamById(teamId, tenantId));

        verifyNoInteractions(teamMapper);
    }

    @Test
    void shouldUpdateTeamNameAndDescription() {
        UUID teamId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        Team team = new Team(mock(Tenant.class), "Old name", "Old description");
        TeamRequest request = new TeamRequest("New name", "New description");
        TeamResponse expected = response("New name", "New description");
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.of(team));
        when(teamRepository.existsByNameAndTenantIdAndIdNot(request.name(), tenantId, teamId)).thenReturn(false);
        when(teamMapper.toResponse(team)).thenReturn(expected);

        assertSame(expected, teamService.updateTeam(teamId, tenantId, request));
        assertEquals("New name", team.getName());
        assertEquals("New description", team.getDescription());
    }

    @Test
    void shouldAllowUpdatingDescriptionWhileKeepingCurrentName() {
        UUID teamId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        Team team = new Team(mock(Tenant.class), "Platform", "Old description");
        TeamRequest request = new TeamRequest("Platform", "New description");
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.of(team));
        when(teamRepository.existsByNameAndTenantIdAndIdNot(request.name(), tenantId, teamId)).thenReturn(false);
        when(teamMapper.toResponse(team)).thenReturn(response("Platform", "New description"));

        teamService.updateTeam(teamId, tenantId, request);

        assertEquals("New description", team.getDescription());
    }

    @Test
    void shouldRejectUpdateToNameUsedByAnotherTeam() {
        UUID teamId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        Team team = new Team(mock(Tenant.class), "Old name", null);
        TeamRequest request = new TeamRequest("Existing name", null);
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.of(team));
        when(teamRepository.existsByNameAndTenantIdAndIdNot(request.name(), tenantId, teamId)).thenReturn(true);

        assertThrows(TeamAlreadyExistsException.class,
                () -> teamService.updateTeam(teamId, tenantId, request));

        assertEquals("Old name", team.getName());
        verifyNoInteractions(teamMapper);
    }

    @Test
    void shouldRejectUpdateWhenTeamDoesNotExistInTenant() {
        UUID teamId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.empty());

        assertThrows(TeamNotFoundException.class,
                () -> teamService.updateTeam(teamId, tenantId, new TeamRequest("Name", null)));

        verify(teamRepository, never()).existsByNameAndTenantIdAndIdNot(any(), any(), any());
        verifyNoInteractions(teamMapper);
    }

    @Test
    void shouldDeleteTeamInsideRequestedTenant() {
        UUID teamId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        Team team = mock(Team.class);
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.of(team));

        teamService.deleteTeam(teamId, tenantId);

        verify(teamRepository).delete(team);
    }

    @Test
    void shouldNotDeleteUnknownOrForeignTenantTeam() {
        UUID teamId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.empty());

        assertThrows(TeamNotFoundException.class, () -> teamService.deleteTeam(teamId, tenantId));

        verify(teamRepository, never()).delete(any());
    }

    private TeamResponse response(String name, String description) {
        return new TeamResponse(UUID.randomUUID(), name, description, Instant.now(), Instant.now());
    }
}
