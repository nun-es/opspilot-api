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
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class TeamService {
    private final TeamRepository teamRepository;
    private final TenantRepository tenantRepository;
    private final TeamMapper teamMapper;

    public TeamService(TeamRepository teamRepository, TenantRepository tenantRepository, TeamMapper teamMapper) {
        this.teamRepository = teamRepository;
        this.tenantRepository = tenantRepository;
        this.teamMapper = teamMapper;
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public TeamResponse createTeam(TeamRequest request, UUID tenantId) {
        if (teamRepository.existsByNameAndTenantId(request.name(), tenantId)) {
            throw new TeamAlreadyExistsException();
        }

        Tenant tenant = tenantRepository.findById(tenantId).orElseThrow(TenantNotFoundException::new);

        Team teamCreated = teamRepository.save(new Team(tenant, request.name(), request.description()));

        return teamMapper.toResponse(teamCreated);
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public List<TeamResponse> findAllTeamByTenant(UUID tenantId) {
        tenantRepository.findById(tenantId).orElseThrow(TenantNotFoundException::new);

        List<Team> response = teamRepository.findAllByTenantId(tenantId);

        return teamMapper.toResponseList(response);
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public TeamResponse findTeamById(UUID teamId, UUID tenantId) {
        Team team = teamRepository.findByIdAndTenantId(teamId, tenantId).orElseThrow(TeamNotFoundException::new);

        return teamMapper.toResponse(team);
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Transactional()
    public TeamResponse updateTeam(UUID teamId, UUID tenantId, TeamRequest request) {
        Team team = teamRepository.findByIdAndTenantId(teamId, tenantId).orElseThrow(TeamNotFoundException::new);
        if (teamRepository.existsByNameAndTenantIdAndIdNot(request.name(), tenantId, teamId)) {
            throw new TeamAlreadyExistsException();
        }
        team.update(request.name(), request.description());

        return teamMapper.toResponse(team);
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public void deleteTeam(UUID teamId, UUID tenantId) {
        Team team = teamRepository.findByIdAndTenantId(teamId, tenantId).orElseThrow(TeamNotFoundException::new);

        teamRepository.delete(team);
    }

}
