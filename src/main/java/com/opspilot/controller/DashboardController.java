package com.opspilot.controller;

import com.opspilot.dto.response.DashboardOverviewResponse;
import com.opspilot.dto.response.DashboardSlaResponse;
import com.opspilot.dto.response.DashboardTeamsResponse;
import com.opspilot.dto.response.DashboardTrendsResponse;
import com.opspilot.enums.TicketPriority;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.DashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/dashboard")
@RequiredArgsConstructor
@Tag(
        name = "Dashboard",
        description = "Tenant-scoped management indicators available to ADMIN and MANAGER users"
)
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
@ApiResponses({
        @ApiResponse(responseCode = "400", description = "Invalid date range or query parameter"),
        @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
        @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden"),
        @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
})
public class DashboardController {

    private static final String FROM_DESCRIPTION =
            "Inclusive start date in UTC (ISO 8601 yyyy-MM-dd). Defaults to 29 days before `to`.";
    private static final String TO_DESCRIPTION =
            "Inclusive end date in UTC (ISO 8601 yyyy-MM-dd). Defaults to the current UTC date.";
    private static final String TEAM_DESCRIPTION =
            "Current assigned team UUID. An unknown or cross-tenant team returns 404.";
    private static final String TEAMS_TEAM_DESCRIPTION =
            "Current assigned team UUID. When supplied, only that team is returned; "
                    + "unknown or cross-tenant teams return 404.";
    private static final String PRIORITY_DESCRIPTION = "Ticket priority filter.";

    private final DashboardService dashboardService;

    @GetMapping("/overview")
    @Operation(
            summary = "Get the ticket overview",
            description = "Returns ticket volume, active workload, SLA risk, SLA breaches and resolution compliance. "
                    + "The cohort contains tickets created in the inclusive UTC date range "
                    + "and uses each ticket's current assigned team. "
                    + "When dates are omitted, the last 30 UTC calendar days are used. ADMIN and MANAGER only."
    )
    @ApiResponse(responseCode = "200", description = "Overview calculated successfully",
            content = @Content(schema = @Schema(implementation = DashboardOverviewResponse.class)))
    public ResponseEntity<DashboardOverviewResponse> overview(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            @Parameter(description = FROM_DESCRIPTION, example = "2026-10-01")
            LocalDate from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            @Parameter(description = TO_DESCRIPTION, example = "2026-10-20")
            LocalDate to,
            @RequestParam(required = false)
            @Parameter(description = TEAM_DESCRIPTION)
            UUID teamId,
            @RequestParam(required = false)
            @Parameter(
                    description = PRIORITY_DESCRIPTION,
                    schema = @Schema(implementation = TicketPriority.class)
            )
            TicketPriority priority
    ) {
        return ResponseEntity.ok(
                dashboardService.overview(CurrentUser.getTenantId(jwt), from, to, teamId, priority));
    }

    @GetMapping("/sla")
    @Operation(
            summary = "Get SLA compliance indicators",
            description = "Returns separate first-response and resolution metrics "
                    + "for tickets created in the inclusive UTC period. "
                    + "Compliance percentages use completed obligations with a deadline; "
                    + "a null percentage means no obligation was completed. "
                    + "Overdue counters include active tickets whose obligation remains pending. "
                    + "Defaults to the last 30 UTC days. ADMIN and MANAGER only."
    )
    @ApiResponse(responseCode = "200", description = "SLA indicators calculated successfully",
            content = @Content(schema = @Schema(implementation = DashboardSlaResponse.class)))
    public ResponseEntity<DashboardSlaResponse> sla(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            @Parameter(description = FROM_DESCRIPTION, example = "2026-10-01")
            LocalDate from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            @Parameter(description = TO_DESCRIPTION, example = "2026-10-20")
            LocalDate to,
            @RequestParam(required = false)
            @Parameter(description = TEAM_DESCRIPTION)
            UUID teamId,
            @RequestParam(required = false)
            @Parameter(
                    description = PRIORITY_DESCRIPTION,
                    schema = @Schema(implementation = TicketPriority.class)
            )
            TicketPriority priority
    ) {
        return ResponseEntity.ok(
                dashboardService.sla(CurrentUser.getTenantId(jwt), from, to, teamId, priority));
    }

    @GetMapping("/teams")
    @Operation(
            summary = "Get team performance indicators",
            description = "Groups tickets created in the inclusive UTC period by current assigned team. "
                    + "Every tenant team is returned even when it has no matching tickets; "
                    + "unassigned tickets appear in `Sem equipe`. "
                    + "Resolution compliance is null when a team has no completed resolution obligation. "
                    + "Defaults to the last 30 UTC days. ADMIN and MANAGER only."
    )
    @ApiResponse(responseCode = "200", description = "Team indicators calculated successfully",
            content = @Content(schema = @Schema(implementation = DashboardTeamsResponse.class)))
    public ResponseEntity<DashboardTeamsResponse> teams(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            @Parameter(description = FROM_DESCRIPTION, example = "2026-10-01")
            LocalDate from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            @Parameter(description = TO_DESCRIPTION, example = "2026-10-20")
            LocalDate to,
            @RequestParam(required = false)
            @Parameter(description = TEAMS_TEAM_DESCRIPTION)
            UUID teamId,
            @RequestParam(required = false)
            @Parameter(
                    description = PRIORITY_DESCRIPTION,
                    schema = @Schema(implementation = TicketPriority.class)
            )
            TicketPriority priority
    ) {
        return ResponseEntity.ok(
                dashboardService.teams(CurrentUser.getTenantId(jwt), from, to, teamId, priority));
    }

    @GetMapping("/trends")
    @Operation(
            summary = "Get daily ticket trends",
            description = "Returns one item for every UTC calendar day in the inclusive period, "
                    + "including days without activity. "
                    + "Creation and resolution are independent events, "
                    + "so a ticket resolved in the period may have been created earlier. "
                    + "Team and priority filters use the ticket's current values. "
                    + "Defaults to the last 30 UTC days. ADMIN and MANAGER only."
    )
    @ApiResponse(responseCode = "200", description = "Daily trend calculated successfully",
            content = @Content(schema = @Schema(implementation = DashboardTrendsResponse.class)))
    public ResponseEntity<DashboardTrendsResponse> trends(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            @Parameter(description = FROM_DESCRIPTION, example = "2026-10-01")
            LocalDate from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            @Parameter(description = TO_DESCRIPTION, example = "2026-10-20")
            LocalDate to,
            @RequestParam(required = false)
            @Parameter(description = TEAM_DESCRIPTION)
            UUID teamId,
            @RequestParam(required = false)
            @Parameter(
                    description = PRIORITY_DESCRIPTION,
                    schema = @Schema(implementation = TicketPriority.class)
            )
            TicketPriority priority
    ) {
        return ResponseEntity.ok(
                dashboardService.trends(CurrentUser.getTenantId(jwt), from, to, teamId, priority));
    }
}
