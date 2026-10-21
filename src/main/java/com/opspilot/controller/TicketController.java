package com.opspilot.controller;

import com.opspilot.dto.request.*;
import com.opspilot.dto.response.TicketCommentResponse;
import com.opspilot.dto.response.TicketHistoryResponse;
import com.opspilot.dto.response.TicketResponse;
import com.opspilot.dto.response.TicketSlaAlertResponse;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.TicketCommentService;
import com.opspilot.service.TicketHistoryService;
import com.opspilot.service.TicketService;
import com.opspilot.service.TicketSlaAlertService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Parameters;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tickets")
@Tag(name = "Tickets")
@SecurityRequirement(name = "bearerAuth")
@RequiredArgsConstructor
public class TicketController {

    private final TicketService ticketService;
    private final TicketHistoryService ticketHistoryService;
    private final TicketCommentService ticketCommentService;
    private final TicketSlaAlertService ticketSlaAlertService;

    @PostMapping
    @Operation(summary = "Create ticket")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Ticket created"),
            @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<TicketResponse> create(
            @Valid @RequestBody CreateTicketRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        TicketResponse response = ticketService.create(
                request,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt)
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    @Operation(
            summary = "List tickets",
            description = "Lists tickets from the authenticated user's organization."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Tickets returned"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized")
    })
    public ResponseEntity<List<TicketResponse>> findAll(
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(
                ticketService.findAllByTenant(CurrentUser.getTenantId(jwt))
        );
    }

    @GetMapping("/{ticketId}")
    @Operation(summary = "Get ticket")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Ticket returned"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<TicketResponse> findById(
            @Parameter(description = "Ticket identifier") @PathVariable UUID ticketId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(ticketService.findTicketById(
                ticketId,
                CurrentUser.getTenantId(jwt)
        ));
    }

    @GetMapping("/{ticketId}/history")
    @Operation(
            summary = "Get ticket history",
            description = "Lists the ticket audit history in chronological order."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Ticket history returned"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<List<TicketHistoryResponse>> findHistory(
            @Parameter(description = "Ticket identifier") @PathVariable UUID ticketId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(ticketHistoryService.findAllByTicket(
                ticketId,
                CurrentUser.getTenantId(jwt)
        ));
    }

    @PostMapping("/{ticketId}/comments")
    @PreAuthorize("!#request.internal() or hasAnyRole('ADMIN', 'MANAGER', 'AGENT')")
    @Operation(summary = "Add ticket comment")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Ticket comment added"),
            @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<TicketCommentResponse> createComment(
            @Parameter(description = "Ticket identifier") @PathVariable UUID ticketId,
            @Valid @RequestBody TicketCommentRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        TicketCommentResponse response = ticketCommentService.create(
                ticketId,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                request
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{ticketId}/comments")
    @Operation(
            summary = "List ticket comments",
            description = "Lists ticket comments in chronological order."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Ticket comments returned"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<List<TicketCommentResponse>> findComments(
            @Parameter(description = "Ticket identifier") @PathVariable UUID ticketId,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ticketCommentService.findAllByTicket(
                ticketId,
                CurrentUser.getTenantId(jwt),
                canViewInternalComments(authentication)
        ));
    }

    @PutMapping("/{ticketId}")
    @Operation(summary = "Update ticket details")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Ticket updated"),
            @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<TicketResponse> update(
            @Parameter(description = "Ticket identifier") @PathVariable UUID ticketId,
            @Valid @RequestBody UpdateTicketRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(ticketService.updateTicket(
                ticketId,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                request
        ));
    }

    @PatchMapping("/{ticketId}/priority")
    @Operation(summary = "Change ticket priority and reapply SLA")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Ticket priority updated"),
            @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<TicketResponse> changePriority(
            @Parameter(description = "Ticket identifier") @PathVariable UUID ticketId,
            @Valid @RequestBody TicketPriorityRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(ticketService.changePriority(
                ticketId,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                request.priority()
        ));
    }

    @PostMapping("/{ticketId}/resolve")
    @Operation(
            summary = "Resolve ticket",
            description = "Marks an active ticket as resolved and records the resolution description."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Ticket resolved"),
            @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound"),
            @ApiResponse(responseCode = "409", ref = "#/components/responses/Conflict")
    })
    public ResponseEntity<TicketResponse> resolveTicket(
            @Parameter(description = "Ticket identifier") @PathVariable UUID ticketId,
            @Valid @RequestBody ResolveTicketRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(ticketService.resolveTicket(
                ticketId,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                request.resolutionDescription()
        ));
    }

    @PatchMapping("/{ticketId}/status")
    @Operation(
            summary = "Change ticket status",
            description = "Changes the ticket status. Use the resolve endpoint when the target status is RESOLVED."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Ticket status updated"),
            @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound"),
            @ApiResponse(responseCode = "409", ref = "#/components/responses/Conflict")
    })
    public ResponseEntity<TicketResponse> changeStatus(
            @Parameter(description = "Ticket identifier") @PathVariable UUID ticketId,
            @Valid @RequestBody TicketStatusRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(ticketService.changeStatus(
                ticketId,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                request.status()
        ));
    }

    @PatchMapping("/{ticketId}/assignee")
    @Operation(summary = "Assign ticket to user")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Ticket assigned to user"),
            @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<TicketResponse> assignUser(
            @Parameter(description = "Ticket identifier") @PathVariable UUID ticketId,
            @Valid @RequestBody TicketAssigneeRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(ticketService.assignUser(
                ticketId,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                request.userId()
        ));
    }

    @PatchMapping("/{ticketId}/team")
    @Operation(summary = "Assign ticket to team")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Ticket assigned to team"),
            @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<TicketResponse> assignTeam(
            @Parameter(description = "Ticket identifier") @PathVariable UUID ticketId,
            @Valid @RequestBody TicketTeamRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(ticketService.assignTeam(
                ticketId,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                request.teamId()
        ));
    }

    @GetMapping("/{ticketId}/sla-alerts")
    @Operation(
            summary = "List ticket SLA alerts",
            description = "Lists SLA alerts for a ticket in the authenticated user's organization. "
                    + "Administrators and managers have organization-wide access; agents need a direct "
                    + "assignment or membership in the assigned team. "
                    + "Supports page, size and sort query parameters; the default sort is createdAt,desc."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Ticket SLA alerts returned"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    @Parameters({
            @Parameter(name = "page", in = ParameterIn.QUERY,
                    description = "Zero-based page index", example = "0"),
            @Parameter(name = "size", in = ParameterIn.QUERY,
                    description = "Number of alerts per page", example = "20"),
            @Parameter(name = "sort", in = ParameterIn.QUERY,
                    description = "Sort criteria as property,direction; repeat for multiple fields",
                    example = "createdAt,desc")
    })
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AGENT')")
    public ResponseEntity<Page<TicketSlaAlertResponse>> findSlaAlerts(
            @Parameter(description = "Ticket identifier") @PathVariable UUID ticketId,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication,
            @PageableDefault(
                    sort = "createdAt",
                    direction = Sort.Direction.DESC
            ) Pageable pageable
    ) {
        boolean organizationWide = hasAnyRole(authentication, "ROLE_ADMIN", "ROLE_MANAGER");

        return ResponseEntity.ok(ticketSlaAlertService.findByTicket(
                ticketId,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                organizationWide,
                pageable
        ));
    }

    private boolean canViewInternalComments(Authentication authentication) {
        return hasAnyRole(authentication, "ROLE_ADMIN", "ROLE_MANAGER", "ROLE_AGENT");
    }

    private boolean hasAnyRole(Authentication authentication, String... roles) {
        List<String> allowedRoles = List.of(roles);
        return authentication.getAuthorities().stream()
                .map(authority -> authority.getAuthority())
                .anyMatch(allowedRoles::contains);
    }
}
