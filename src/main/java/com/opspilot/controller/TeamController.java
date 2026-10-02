package com.opspilot.controller;

import com.opspilot.dto.request.TeamRequest;
import com.opspilot.dto.response.TeamResponse;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.TeamService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/teams")
public class TeamController {
    private final TeamService teamService;

    public TeamController(TeamService teamService) {
        this.teamService = teamService;
    }

    @PostMapping
    public ResponseEntity<TeamResponse> create(@Valid @RequestBody TeamRequest request, @AuthenticationPrincipal Jwt jwt) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        TeamResponse response = teamService.createTeam(request, tenantId);

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<List<TeamResponse>> findAll(@AuthenticationPrincipal Jwt jwt) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        List<TeamResponse> responses = teamService.findAllTeamByTenant(tenantId);

        return ResponseEntity.ok(responses);
    }

    @GetMapping("/{teamId}")
    public ResponseEntity<TeamResponse> findById(@PathVariable() UUID teamId, @AuthenticationPrincipal Jwt jwt) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        TeamResponse response = teamService.findTeamById(teamId, tenantId);

        return ResponseEntity.ok(response);
    }

    @PutMapping("/{teamId}")
    public ResponseEntity<TeamResponse> update(@PathVariable() UUID teamId, @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody TeamRequest request) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        TeamResponse response = teamService.updateTeam(teamId, tenantId, request);

        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{teamId}")
    public ResponseEntity<Void> delete(@PathVariable() UUID teamId, @AuthenticationPrincipal Jwt jwt) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        teamService.deleteTeam(teamId, tenantId);

        return ResponseEntity.noContent().build();
    }

}
