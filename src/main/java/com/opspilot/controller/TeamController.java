package com.opspilot.controller;

import com.opspilot.dto.request.TeamRequest;
import com.opspilot.dto.response.TeamResponse;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.TeamService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "Teams")
@SecurityRequirement(name = "bearerAuth")
public class TeamController {
    private final TeamService teamService;

    public TeamController(TeamService teamService) {
        this.teamService = teamService;
    }

    @PostMapping
    @Operation(summary = "Create team")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Team created"),
            @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound"),
            @ApiResponse(responseCode = "409", ref = "#/components/responses/Conflict")
    })
    public ResponseEntity<TeamResponse> create(@Valid @RequestBody TeamRequest request, @AuthenticationPrincipal Jwt jwt) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        TeamResponse response = teamService.createTeam(request, tenantId);

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    @Operation(summary = "List teams", description = "Lists teams from the authenticated user's organization.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Teams returned"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<List<TeamResponse>> findAll(@AuthenticationPrincipal Jwt jwt) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        List<TeamResponse> responses = teamService.findAllTeamByTenant(tenantId);

        return ResponseEntity.ok(responses);
    }

    @GetMapping("/{teamId}")
    @Operation(summary = "Get team")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Team returned"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<TeamResponse> findById(
            @Parameter(description = "Team identifier") @PathVariable UUID teamId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        TeamResponse response = teamService.findTeamById(teamId, tenantId);

        return ResponseEntity.ok(response);
    }

    @PutMapping("/{teamId}")
    @Operation(summary = "Update team")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Team updated"),
            @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound"),
            @ApiResponse(responseCode = "409", ref = "#/components/responses/Conflict")
    })
    public ResponseEntity<TeamResponse> update(
            @Parameter(description = "Team identifier") @PathVariable UUID teamId,
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody TeamRequest request
    ) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        TeamResponse response = teamService.updateTeam(teamId, tenantId, request);

        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{teamId}")
    @Operation(summary = "Delete team")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Team deleted"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<Void> delete(
            @Parameter(description = "Team identifier") @PathVariable UUID teamId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        teamService.deleteTeam(teamId, tenantId);

        return ResponseEntity.noContent().build();
    }

}
