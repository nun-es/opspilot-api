package com.opspilot.controller;

import com.opspilot.dto.request.IncidentSeverityRequest;
import com.opspilot.dto.request.IncidentStatusRequest;
import com.opspilot.dto.request.IncidentTicketRequest;
import com.opspilot.dto.response.IncidentContainmentResponse;
import com.opspilot.dto.response.IncidentHistoryResponse;
import com.opspilot.dto.response.IncidentResponse;
import com.opspilot.dto.response.IncidentSummaryResponse;
import com.opspilot.enums.IncidentSeverity;
import com.opspilot.enums.IncidentStatus;
import com.opspilot.exception.InvalidIncidentQueryException;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.IncidentContainmentCopilotService;
import com.opspilot.service.IncidentRealtimeService;
import com.opspilot.service.IncidentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/incidents")
@Tag(name = "Incidents")
@SecurityRequirement(name = "bearerAuth")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','MANAGER','AGENT')")
public class IncidentController {

    // Note: handler method names feed the OpenAPI operationId, so renaming
    // them changes the published API document.

    private static final String MANAGEMENT_ROLES = "hasAnyRole('ADMIN','MANAGER')";
    private static final int MAX_PAGE_SIZE = 100;
    private static final List<String> SUPPORTED_SORTS =
            List.of("created-desc", "created-asc", "severity-desc");

    private final IncidentService service;
    private final IncidentContainmentCopilotService containmentService;
    private final IncidentRealtimeService realtimeService;

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Stream tenant incident updates")
    public SseEmitter stream(@AuthenticationPrincipal Jwt jwt) {
        return realtimeService.subscribe(CurrentUser.getTenantId(jwt));
    }

    @GetMapping
    @Operation(summary = "List incidents with tenant-safe filters and pagination")
    public Page<IncidentResponse> list(
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) IncidentStatus status,
            @RequestParam(required = false) IncidentSeverity severity,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "created-desc") String sort
    ) {
        validatePageRequest(page, size, sort);

        return service.findPage(
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                hasOrganizationWideAccess(authentication),
                status,
                severity,
                search,
                sort,
                PageRequest.of(page, size)
        );
    }

    @GetMapping("/summary")
    @Operation(summary = "Incident counts")
    public IncidentSummaryResponse summary(
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication
    ) {
        return service.summary(
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                hasOrganizationWideAccess(authentication)
        );
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get incident details")
    public IncidentResponse get(
            @PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication
    ) {
        return service.find(
                id,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                hasOrganizationWideAccess(authentication)
        );
    }

    @GetMapping("/{id}/containment")
    @Operation(summary = "Get deterministic incident containment priorities and current recommendations")
    public IncidentContainmentResponse containment(
            @PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication
    ) {
        return containmentService.get(
                id,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                hasOrganizationWideAccess(authentication)
        );
    }

    @PostMapping("/{id}/containment/recommendations")
    @Operation(summary = "Generate incident containment recommendations on demand")
    public IncidentContainmentResponse generateContainment(
            @PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication
    ) {
        return containmentService.generate(
                id,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                hasOrganizationWideAccess(authentication)
        );
    }

    @GetMapping("/by-ticket/{ticketId}")
    @Operation(summary = "List incidents related to a ticket")
    public List<IncidentResponse> byTicket(
            @PathVariable UUID ticketId,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication
    ) {
        return service.findByTicket(
                ticketId,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                hasOrganizationWideAccess(authentication)
        );
    }

    @GetMapping("/{id}/history")
    @Operation(summary = "Incident audit timeline")
    public List<IncidentHistoryResponse> history(
            @PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication
    ) {
        return service.history(
                id,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                hasOrganizationWideAccess(authentication)
        );
    }

    @PostMapping("/{id}/confirm")
    @PreAuthorize(MANAGEMENT_ROLES)
    @Operation(summary = "Confirm a suggested incident")
    public IncidentResponse confirm(
            @PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return service.confirm(
                id,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt)
        );
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize(MANAGEMENT_ROLES)
    @Operation(summary = "Reject a suggested incident")
    public IncidentResponse reject(
            @PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return service.reject(
                id,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt)
        );
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize(MANAGEMENT_ROLES)
    @Operation(summary = "Change incident status")
    public IncidentResponse status(
            @PathVariable UUID id,
            @Valid @RequestBody IncidentStatusRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return service.changeStatus(
                id,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                request.status()
        );
    }

    @PatchMapping("/{id}/severity")
    @PreAuthorize(MANAGEMENT_ROLES)
    @Operation(summary = "Change incident severity")
    public IncidentResponse severity(
            @PathVariable UUID id,
            @Valid @RequestBody IncidentSeverityRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return service.changeSeverity(
                id,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                request.severity()
        );
    }

    @PostMapping("/{id}/tickets")
    @PreAuthorize(MANAGEMENT_ROLES)
    @Operation(summary = "Manually associate a ticket")
    public IncidentResponse add(
            @PathVariable UUID id,
            @Valid @RequestBody IncidentTicketRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return service.addTicket(
                id,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                request.ticketId()
        );
    }

    @DeleteMapping("/{id}/tickets/{ticketId}")
    @PreAuthorize(MANAGEMENT_ROLES)
    @Operation(summary = "Remove an incident ticket")
    public IncidentResponse remove(
            @PathVariable UUID id,
            @PathVariable UUID ticketId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return service.removeTicket(
                id,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                ticketId
        );
    }

    /** Admins and managers see every incident; agents only those of their tickets. */
    private boolean hasOrganizationWideAccess(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .map(authority -> authority.getAuthority())
                .anyMatch(role -> role.equals("ROLE_ADMIN") || role.equals("ROLE_MANAGER"));
    }

    private void validatePageRequest(int page, int size, String sort) {
        boolean validPage = page >= 0;
        boolean validSize = size >= 1 && size <= MAX_PAGE_SIZE;
        boolean validSort = SUPPORTED_SORTS.contains(sort);

        if (!validPage || !validSize || !validSort) {
            throw new InvalidIncidentQueryException();
        }
    }
}
