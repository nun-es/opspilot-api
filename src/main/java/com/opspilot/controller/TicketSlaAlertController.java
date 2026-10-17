package com.opspilot.controller;

import com.opspilot.dto.response.TicketSlaAlertResponse;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.TicketSlaAlertService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Parameters;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/sla-alerts")
@Tag(name = "SLA Alerts")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
public class TicketSlaAlertController {

    private final TicketSlaAlertService ticketSlaAlertService;

    @GetMapping
    @Operation(
            summary = "List SLA alerts",
            description = "Lists organization SLA alerts for administrators and managers, "
                    + "or alerts for tickets assigned to the authenticated agent or one of their teams. "
                    + "Supports page, size and sort query parameters; the default sort is createdAt,desc."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "SLA alerts returned"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden")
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
    public ResponseEntity<Page<TicketSlaAlertResponse>> findAll(
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication,
            @PageableDefault(
                    sort = "createdAt",
                    direction = Sort.Direction.DESC
            ) Pageable pageable
    ) {
        return ResponseEntity.ok(ticketSlaAlertService.findAll(
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                canViewOrganization(authentication),
                pageable
        ));
    }

    @GetMapping("/{alertId}")
    @Operation(
            summary = "Get SLA alert",
            description = "Returns an SLA alert from the authenticated user's organization. "
                    + "Agents can access only alerts for tickets assigned directly or through team membership."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "SLA alert returned"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AGENT')")
    public ResponseEntity<TicketSlaAlertResponse> findById(
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication,
            @Parameter(description = "SLA alert identifier") @PathVariable UUID alertId
    ) {
        return ResponseEntity.ok(ticketSlaAlertService.findById(
                alertId,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                canViewOrganization(authentication)
        ));
    }

    private boolean canViewOrganization(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority).filter(Objects::nonNull)
                .anyMatch(authority -> authority.equals("ROLE_ADMIN")
                        || authority.equals("ROLE_MANAGER"));
    }
}
