package com.opspilot.controller;

import com.opspilot.dto.request.*;
import com.opspilot.dto.response.*;
import com.opspilot.enums.*;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.IncidentService;
import com.opspilot.service.IncidentContainmentCopilotService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import com.opspilot.exception.InvalidIncidentQueryException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.http.MediaType;
import com.opspilot.service.IncidentRealtimeService;

import java.util.List;
import java.util.UUID;

@RestController @RequestMapping("/api/v1/incidents") @Tag(name="Incidents")
@SecurityRequirement(name="bearerAuth") @RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','MANAGER','AGENT')")
public class IncidentController {
    private final IncidentService service;
    private final IncidentContainmentCopilotService containmentService;
    private final IncidentRealtimeService realtimeService;
    @GetMapping(value="/stream", produces=MediaType.TEXT_EVENT_STREAM_VALUE) @Operation(summary="Stream tenant incident updates")
    public SseEmitter stream(@AuthenticationPrincipal Jwt jwt){return realtimeService.subscribe(CurrentUser.getTenantId(jwt));}
    @GetMapping @Operation(summary="List incidents with tenant-safe filters and pagination")
    public Page<IncidentResponse> list(@AuthenticationPrincipal Jwt jwt,Authentication auth,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="10")int size,@RequestParam(required=false)IncidentStatus status,@RequestParam(required=false)IncidentSeverity severity,@RequestParam(required=false)String search,@RequestParam(defaultValue="created-desc")String sort){validate(page,size,sort);return service.findPage(CurrentUser.getTenantId(jwt),CurrentUser.getUserId(jwt),privileged(auth),status,severity,search,sort,PageRequest.of(page,size));}
    @GetMapping("/summary") @Operation(summary="Incident counts") public IncidentSummaryResponse summary(@AuthenticationPrincipal Jwt jwt,Authentication auth){return service.summary(CurrentUser.getTenantId(jwt),CurrentUser.getUserId(jwt),privileged(auth));}
    @GetMapping("/{id}") @Operation(summary="Get incident details") public IncidentResponse get(@PathVariable UUID id,@AuthenticationPrincipal Jwt jwt,Authentication auth){return service.find(id,CurrentUser.getTenantId(jwt),CurrentUser.getUserId(jwt),privileged(auth));}
    @GetMapping("/{id}/containment") @Operation(summary="Get deterministic incident containment priorities and current recommendations")
    public IncidentContainmentResponse containment(@PathVariable UUID id,@AuthenticationPrincipal Jwt jwt,Authentication auth){return containmentService.get(id,CurrentUser.getTenantId(jwt),CurrentUser.getUserId(jwt),privileged(auth));}
    @PostMapping("/{id}/containment/recommendations") @Operation(summary="Generate incident containment recommendations on demand")
    public IncidentContainmentResponse generateContainment(@PathVariable UUID id,@AuthenticationPrincipal Jwt jwt,Authentication auth){return containmentService.generate(id,CurrentUser.getTenantId(jwt),CurrentUser.getUserId(jwt),privileged(auth));}
    @GetMapping("/by-ticket/{ticketId}") @Operation(summary="List incidents related to a ticket") public List<IncidentResponse> byTicket(@PathVariable UUID ticketId,@AuthenticationPrincipal Jwt jwt,Authentication auth){return service.findByTicket(ticketId,CurrentUser.getTenantId(jwt),CurrentUser.getUserId(jwt),privileged(auth));}
    @PostMapping("/{id}/confirm") @PreAuthorize("hasAnyRole('ADMIN','MANAGER')") @Operation(summary="Confirm a suggested incident") public IncidentResponse confirm(@PathVariable UUID id,@AuthenticationPrincipal Jwt jwt){return service.confirm(id,CurrentUser.getTenantId(jwt),CurrentUser.getUserId(jwt));}
    @PostMapping("/{id}/reject") @PreAuthorize("hasAnyRole('ADMIN','MANAGER')") @Operation(summary="Reject a suggested incident") public IncidentResponse reject(@PathVariable UUID id,@AuthenticationPrincipal Jwt jwt){return service.reject(id,CurrentUser.getTenantId(jwt),CurrentUser.getUserId(jwt));}
    @PatchMapping("/{id}/status") @PreAuthorize("hasAnyRole('ADMIN','MANAGER')") @Operation(summary="Change incident status") public IncidentResponse status(@PathVariable UUID id,@Valid @RequestBody IncidentStatusRequest request,@AuthenticationPrincipal Jwt jwt){return service.changeStatus(id,CurrentUser.getTenantId(jwt),CurrentUser.getUserId(jwt),request.status());}
    @PatchMapping("/{id}/severity") @PreAuthorize("hasAnyRole('ADMIN','MANAGER')") @Operation(summary="Change incident severity") public IncidentResponse severity(@PathVariable UUID id,@Valid @RequestBody IncidentSeverityRequest request,@AuthenticationPrincipal Jwt jwt){return service.changeSeverity(id,CurrentUser.getTenantId(jwt),CurrentUser.getUserId(jwt),request.severity());}
    @PostMapping("/{id}/tickets") @PreAuthorize("hasAnyRole('ADMIN','MANAGER')") @Operation(summary="Manually associate a ticket") public IncidentResponse add(@PathVariable UUID id,@Valid @RequestBody IncidentTicketRequest request,@AuthenticationPrincipal Jwt jwt){return service.addTicket(id,CurrentUser.getTenantId(jwt),CurrentUser.getUserId(jwt),request.ticketId());}
    @DeleteMapping("/{id}/tickets/{ticketId}") @PreAuthorize("hasAnyRole('ADMIN','MANAGER')") @Operation(summary="Remove an incident ticket") public IncidentResponse remove(@PathVariable UUID id,@PathVariable UUID ticketId,@AuthenticationPrincipal Jwt jwt){return service.removeTicket(id,CurrentUser.getTenantId(jwt),CurrentUser.getUserId(jwt),ticketId);}
    @GetMapping("/{id}/history") @Operation(summary="Incident audit timeline") public List<IncidentHistoryResponse> history(@PathVariable UUID id,@AuthenticationPrincipal Jwt jwt,Authentication auth){return service.history(id,CurrentUser.getTenantId(jwt),CurrentUser.getUserId(jwt),privileged(auth));}
    private boolean privileged(Authentication auth){return auth.getAuthorities().stream().anyMatch(a->a.getAuthority().equals("ROLE_ADMIN")||a.getAuthority().equals("ROLE_MANAGER"));}
    private void validate(int page,int size,String sort){if(page<0||size<1||size>100||!List.of("created-desc","created-asc","severity-desc").contains(sort))throw new InvalidIncidentQueryException();}
}
