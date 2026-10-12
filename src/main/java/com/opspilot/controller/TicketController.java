package com.opspilot.controller;

import com.opspilot.dto.request.*;
import com.opspilot.dto.response.TicketCommentResponse;
import com.opspilot.dto.response.TicketHistoryResponse;
import com.opspilot.dto.response.TicketResponse;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.TicketCommentService;
import com.opspilot.service.TicketHistoryService;
import com.opspilot.service.TicketService;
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
@RequestMapping("/api/v1/tickets")
@Tag(name = "Tickets")
@SecurityRequirement(name = "bearerAuth")
public class TicketController {

    private final TicketService ticketService;
    private final TicketHistoryService ticketHistoryService;
    private final TicketCommentService ticketCommentService;

    public TicketController(
            TicketService ticketService,
            TicketHistoryService ticketHistoryService,
            TicketCommentService ticketCommentService
    ) {
        this.ticketService = ticketService;
        this.ticketHistoryService = ticketHistoryService;
        this.ticketCommentService = ticketCommentService;
    }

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
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(ticketCommentService.findAllByTicket(
                ticketId,
                CurrentUser.getTenantId(jwt)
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
}
