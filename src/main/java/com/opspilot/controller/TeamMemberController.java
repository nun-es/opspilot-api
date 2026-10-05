package com.opspilot.controller;

import com.opspilot.dto.request.TeamMemberRequest;
import com.opspilot.dto.response.TeamMemberResponse;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.TeamMemberService;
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
@RequestMapping("/api/v1/teams/{teamId}/members")
@Tag(name = "Team Members")
@SecurityRequirement(name = "bearerAuth")
public class TeamMemberController {

    private final TeamMemberService teamMemberService;

    public TeamMemberController(
            TeamMemberService teamMemberService
    ) {
        this.teamMemberService = teamMemberService;
    }

    @PostMapping
    @Operation(summary = "Add team member")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Member added"),
            @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound"),
            @ApiResponse(responseCode = "409", ref = "#/components/responses/Conflict")
    })
    public ResponseEntity<TeamMemberResponse> addMember(
            @Parameter(description = "Team identifier") @PathVariable UUID teamId,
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
    @Operation(summary = "List team members")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Members returned"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<List<TeamMemberResponse>> findAll(
            @Parameter(description = "Team identifier") @PathVariable UUID teamId,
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
    @Operation(summary = "Remove team member")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Member removed"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<Void> removeMember(
            @Parameter(description = "Team identifier") @PathVariable UUID teamId,
            @Parameter(description = "User identifier") @PathVariable UUID userId,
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
