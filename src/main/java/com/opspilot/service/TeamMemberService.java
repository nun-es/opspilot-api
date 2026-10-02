package com.opspilot.service;

import com.opspilot.dto.response.TeamMemberResponse;
import com.opspilot.exception.TeamMemberAlreadyExistsException;
import com.opspilot.exception.TeamMemberNotFoundException;
import com.opspilot.exception.TeamNotFoundException;
import com.opspilot.exception.UserNotFoundException;
import com.opspilot.mapper.TeamMemberMapper;
import com.opspilot.model.Team;
import com.opspilot.model.TeamMember;
import com.opspilot.model.User;
import com.opspilot.repository.TeamMemberRepository;
import com.opspilot.repository.TeamRepository;
import com.opspilot.repository.UserRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class TeamMemberService {

    private final TeamMemberRepository teamMemberRepository;
    private final UserRepository userRepository;
    private final TeamRepository teamRepository;
    private final TeamMemberMapper teamMemberMapper;

    public TeamMemberService(
            TeamMemberRepository teamMemberRepository,
            UserRepository userRepository,
            TeamRepository teamRepository,
            TeamMemberMapper teamMemberMapper
    ) {
        this.teamMemberRepository = teamMemberRepository;
        this.userRepository = userRepository;
        this.teamRepository = teamRepository;
        this.teamMemberMapper = teamMemberMapper;
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Transactional
    public TeamMemberResponse addMember(
            UUID teamId,
            UUID userId,
            UUID tenantId
    ) {
        User user = userRepository
                .findByIdAndTenantId(userId, tenantId)
                .orElseThrow(UserNotFoundException::new);

        Team team = teamRepository
                .findByIdAndTenantId(teamId, tenantId)
                .orElseThrow(TeamNotFoundException::new);

        if (teamMemberRepository.existsByTeamIdAndUserId(teamId, userId)) {
            throw new TeamMemberAlreadyExistsException();
        }

        TeamMember teamMemberCreated =
                teamMemberRepository.save(
                        new TeamMember(team, user)
                );

        return teamMemberMapper.toResponse(teamMemberCreated);
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Transactional
    public void removeMember(
            UUID teamId,
            UUID userId,
            UUID tenantId
    ) {
        teamRepository
                .findByIdAndTenantId(teamId, tenantId)
                .orElseThrow(TeamNotFoundException::new);

        TeamMember teamMember = teamMemberRepository
                .findByTeamIdAndUserId(teamId, userId)
                .orElseThrow(TeamMemberNotFoundException::new);

        teamMemberRepository.delete(teamMember);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public List<TeamMemberResponse> findMembersByTeam(
            UUID teamId,
            UUID tenantId
    ) {
        teamRepository
                .findByIdAndTenantId(teamId, tenantId)
                .orElseThrow(TeamNotFoundException::new);

        List<TeamMember> members =
                teamMemberRepository.findAllByTeamId(teamId);

        return teamMemberMapper.toResponseList(members);
    }
}
