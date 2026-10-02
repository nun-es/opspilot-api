package com.opspilot.service;

import com.opspilot.dto.response.TeamMemberResponse;
import com.opspilot.exception.TeamMemberAlreadyExistsException;
import com.opspilot.exception.TeamMemberNotFoundException;
import com.opspilot.exception.TeamNotFoundException;
import com.opspilot.exception.UserNotFoundException;
import com.opspilot.mapper.TeamMemberMapper;
import com.opspilot.model.Team;
import com.opspilot.model.TeamMember;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import com.opspilot.repository.TeamMemberRepository;
import com.opspilot.repository.TeamRepository;
import com.opspilot.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.opspilot.enums.UserStatus.ACTIVE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TeamMemberServiceTest {

    @Mock
    private TeamMemberRepository teamMemberRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private TeamRepository teamRepository;
    @Mock
    private TeamMemberMapper teamMemberMapper;

    private TeamMemberService teamMemberService;

    @BeforeEach
    void setUp() {
        teamMemberService = new TeamMemberService(
                teamMemberRepository, userRepository, teamRepository, teamMemberMapper
        );
    }

    @Test
    void shouldAddUserToTeamInsideAuthenticatedTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Tenant tenant = tenant(tenantId);
        Team team = team(teamId, tenant);
        User user = user(userId, tenant);
        TeamMemberResponse expected = response(userId);
        when(userRepository.findByIdAndTenantId(userId, tenantId)).thenReturn(Optional.of(user));
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.of(team));
        when(teamMemberRepository.existsByTeamIdAndUserId(teamId, userId)).thenReturn(false);
        when(teamMemberRepository.save(any(TeamMember.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(teamMemberMapper.toResponse(any(TeamMember.class))).thenReturn(expected);

        assertSame(expected, teamMemberService.addMember(teamId, userId, tenantId));

        ArgumentCaptor<TeamMember> captor = ArgumentCaptor.forClass(TeamMember.class);
        verify(teamMemberRepository).save(captor.capture());
        assertSame(team, captor.getValue().getTeam());
        assertSame(user, captor.getValue().getUser());
        assertSame(tenant, captor.getValue().getTenant());
    }

    @Test
    void shouldRejectAddingSameUserTwice() {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Tenant tenant = tenant(tenantId);
        when(userRepository.findByIdAndTenantId(userId, tenantId)).thenReturn(Optional.of(user(userId, tenant)));
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.of(team(teamId, tenant)));
        when(teamMemberRepository.existsByTeamIdAndUserId(teamId, userId)).thenReturn(true);

        assertThrows(TeamMemberAlreadyExistsException.class,
                () -> teamMemberService.addMember(teamId, userId, tenantId));

        verify(teamMemberRepository, never()).save(any());
        verifyNoInteractions(teamMemberMapper);
    }

    @Test
    void shouldRejectUnknownOrForeignTenantUserBeforeLoadingTeam() {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(userRepository.findByIdAndTenantId(userId, tenantId)).thenReturn(Optional.empty());

        assertThrows(UserNotFoundException.class,
                () -> teamMemberService.addMember(UUID.randomUUID(), userId, tenantId));

        verifyNoInteractions(teamRepository, teamMemberRepository, teamMemberMapper);
    }

    @Test
    void shouldRejectUnknownOrForeignTenantTeam() {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Tenant tenant = tenant(tenantId);
        when(userRepository.findByIdAndTenantId(userId, tenantId)).thenReturn(Optional.of(user(userId, tenant)));
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.empty());

        assertThrows(TeamNotFoundException.class,
                () -> teamMemberService.addMember(teamId, userId, tenantId));

        verifyNoInteractions(teamMemberRepository, teamMemberMapper);
    }

    @Test
    void shouldListMembersOnlyAfterValidatingTeamTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        Team team = mock(Team.class);
        List<TeamMember> members = List.of(mock(TeamMember.class), mock(TeamMember.class));
        List<TeamMemberResponse> expected = List.of(response(UUID.randomUUID()), response(UUID.randomUUID()));
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.of(team));
        when(teamMemberRepository.findAllByTeamId(teamId)).thenReturn(members);
        when(teamMemberMapper.toResponseList(members)).thenReturn(expected);

        assertSame(expected, teamMemberService.findMembersByTeam(teamId, tenantId));
    }

    @Test
    void shouldNotExposeMembersWhenTeamIsUnknownOrFromAnotherTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.empty());

        assertThrows(TeamNotFoundException.class,
                () -> teamMemberService.findMembersByTeam(teamId, tenantId));

        verifyNoInteractions(teamMemberRepository, teamMemberMapper);
    }

    @Test
    void shouldRemoveExistingMemberFromTeamInsideTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        TeamMember member = mock(TeamMember.class);
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.of(mock(Team.class)));
        when(teamMemberRepository.findByTeamIdAndUserId(teamId, userId)).thenReturn(Optional.of(member));

        teamMemberService.removeMember(teamId, userId, tenantId);

        verify(teamMemberRepository).delete(member);
    }

    @Test
    void shouldRejectRemovalWhenTeamIsUnknownOrFromAnotherTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.empty());

        assertThrows(TeamNotFoundException.class,
                () -> teamMemberService.removeMember(teamId, UUID.randomUUID(), tenantId));

        verifyNoInteractions(teamMemberRepository);
    }

    @Test
    void shouldRejectRemovalWhenAssociationDoesNotExist() {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(teamRepository.findByIdAndTenantId(teamId, tenantId)).thenReturn(Optional.of(mock(Team.class)));
        when(teamMemberRepository.findByTeamIdAndUserId(teamId, userId)).thenReturn(Optional.empty());

        assertThrows(TeamMemberNotFoundException.class,
                () -> teamMemberService.removeMember(teamId, userId, tenantId));

        verify(teamMemberRepository, never()).delete(any());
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
        User user = new User(tenant, "User", "user-" + id + "@example.com", "hash", ACTIVE);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    private TeamMemberResponse response(UUID userId) {
        return new TeamMemberResponse(
                UUID.randomUUID(), userId, "User", "user@example.com", Instant.now()
        );
    }
}
