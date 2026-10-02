package com.opspilot.controller;

import com.opspilot.dto.request.TeamMemberRequest;
import com.opspilot.dto.response.TeamMemberResponse;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.TeamMemberService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/teams/{teamId}/members")
public class TeamMemberController {

    private final TeamMemberService teamMemberService;

    public TeamMemberController(
            TeamMemberService teamMemberService
    ) {
        this.teamMemberService = teamMemberService;
    }

    @PostMapping
    public ResponseEntity<TeamMemberResponse> addMember(
            @PathVariable UUID teamId,
            @Valid @RequestBody TeamMemberRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        TeamMemberResponse response =
                teamMemberService.addMember(
                        teamId,
                        request.userId(),
                        tenantId
                );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    @GetMapping
    public ResponseEntity<List<TeamMemberResponse>> findAll(
            @PathVariable UUID teamId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        List<TeamMemberResponse> response =
                teamMemberService.findMembersByTeam(
                        teamId,
                        tenantId
                );

        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{userId}")
    public ResponseEntity<Void> removeMember(
            @PathVariable UUID teamId,
            @PathVariable UUID userId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        teamMemberService.removeMember(
                teamId,
                userId,
                tenantId
        );

        return ResponseEntity.noContent().build();
    }
}