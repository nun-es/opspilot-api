package com.opspilot.controller;

import com.opspilot.dto.response.TicketAiAnalysisResponse;
import com.opspilot.dto.response.TicketResponse;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.TicketAiService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tickets/{ticketId}/ai-analysis")
public class TicketAiController {

    private final TicketAiService ticketAiService;

    public TicketAiController(TicketAiService ticketAiService) {
        this.ticketAiService = ticketAiService;
    }

    @GetMapping
    public ResponseEntity<TicketAiAnalysisResponse> findByTicket(
            @PathVariable UUID ticketId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(ticketAiService.findByTicket(ticketId, CurrentUser.getTenantId(jwt)));
    }

    @PostMapping("/accept")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AGENT')")
    public ResponseEntity<TicketResponse> acceptSuggestion(@PathVariable UUID ticketId, @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(ticketAiService.acceptSuggestion(
                ticketId,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt)));
    }

    @PostMapping("/reject")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AGENT')")
    public ResponseEntity<TicketAiAnalysisResponse> rejectSuggestion(@PathVariable UUID ticketId, @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(ticketAiService.rejectSuggestion(ticketId, CurrentUser.getTenantId(jwt)));
    }

    @PostMapping("/retry")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AGENT')")
    public ResponseEntity<TicketAiAnalysisResponse> retry(@PathVariable UUID ticketId,@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.accepted().body(ticketAiService.retry(ticketId, CurrentUser.getTenantId(jwt)));
    }
}
