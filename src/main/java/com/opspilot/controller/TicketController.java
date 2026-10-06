package com.opspilot.controller;

import com.opspilot.dto.request.CreateTicketRequest;
import com.opspilot.dto.request.TicketAssigneeRequest;
import com.opspilot.dto.request.TicketPriorityRequest;
import com.opspilot.dto.request.TicketStatusRequest;
import com.opspilot.dto.request.TicketTeamRequest;
import com.opspilot.dto.request.UpdateTicketRequest;
import com.opspilot.dto.response.TicketResponse;
import com.opspilot.security.CurrentUser;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tickets")
@Tag(name = "Tickets")
@SecurityRequirement(name = "bearerAuth")
public class TicketController {

    private final TicketService ticketService;

    public TicketController(TicketService ticketService) {
        this.ticketService = ticketService;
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
                request.priority()
        ));
    }

    @PatchMapping("/{ticketId}/status")
    @Operation(summary = "Change ticket status")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Ticket status updated"),
            @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<TicketResponse> changeStatus(
            @Parameter(description = "Ticket identifier") @PathVariable UUID ticketId,
            @Valid @RequestBody TicketStatusRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(ticketService.changeStatus(
                ticketId,
                CurrentUser.getTenantId(jwt),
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
                request.teamId()
        ));
    }
}
