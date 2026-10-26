package com.opspilot.controller;

import com.opspilot.dto.request.SlaPolicyRequest;
import com.opspilot.dto.request.SlaCalendarRequest;
import com.opspilot.dto.response.SlaPolicyResponse;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.SlaPolicyService;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/sla-policies")
@Tag(name = "SLA Policies")
@SecurityRequirement(name = "bearerAuth")
public class SlaPolicyController {

    private final SlaPolicyService slaPolicyService;

    public SlaPolicyController(SlaPolicyService slaPolicyService) {
        this.slaPolicyService = slaPolicyService;
    }

    @PostMapping
    @Operation(summary = "Create SLA policy")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "SLA policy created"),
            @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<SlaPolicyResponse> create(
            @Valid @RequestBody SlaPolicyRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SlaPolicyResponse response = slaPolicyService.create(
                request,
                CurrentUser.getTenantId(jwt)
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    @Operation(
            summary = "List SLA policies",
            description = "Lists SLA policies from the authenticated user's organization."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "SLA policies returned"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<List<SlaPolicyResponse>> findAllByTenant(
            @AuthenticationPrincipal Jwt jwt
    ) {
        List<SlaPolicyResponse> responses = slaPolicyService.findAllByTenant(
                CurrentUser.getTenantId(jwt)
        );

        return ResponseEntity.ok(responses);
    }

    @GetMapping("/{slaPolicyId}")
    @Operation(summary = "Get SLA policy")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "SLA policy returned"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<SlaPolicyResponse> findById(
            @Parameter(description = "SLA policy identifier") @PathVariable UUID slaPolicyId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SlaPolicyResponse response = slaPolicyService.findById(
                slaPolicyId,
                CurrentUser.getTenantId(jwt)
        );

        return ResponseEntity.ok(response);
    }

    @PutMapping("/{slaPolicyId}")
    @Operation(summary = "Update SLA policy")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "SLA policy updated"),
            @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<SlaPolicyResponse> update(
            @Parameter(description = "SLA policy identifier") @PathVariable UUID slaPolicyId,
            @Valid @RequestBody SlaPolicyRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SlaPolicyResponse response = slaPolicyService.update(
                slaPolicyId,
                CurrentUser.getTenantId(jwt),
                request
        );

        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{slaPolicyId}")
    @Operation(summary = "Delete SLA policy")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "SLA policy deleted"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<Void> delete(
            @Parameter(description = "SLA policy identifier") @PathVariable UUID slaPolicyId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        slaPolicyService.delete(slaPolicyId, CurrentUser.getTenantId(jwt));

        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{slaPolicyId}/calendar")
    public ResponseEntity<java.util.Map<String, UUID>> calendar(@PathVariable UUID slaPolicyId,@AuthenticationPrincipal Jwt jwt) {
        java.util.Map<String,UUID> result=new java.util.HashMap<>();result.put("calendarId",slaPolicyService.findCalendar(slaPolicyId, CurrentUser.getTenantId(jwt)));return ResponseEntity.ok(result);
    }

    @PutMapping("/{slaPolicyId}/calendar")
    public ResponseEntity<java.util.Map<String, UUID>> calendar(@PathVariable UUID slaPolicyId,@RequestBody SlaCalendarRequest request,@AuthenticationPrincipal Jwt jwt) {
        java.util.Map<String,UUID> result=new java.util.HashMap<>();result.put("calendarId",slaPolicyService.associateCalendar(slaPolicyId, CurrentUser.getTenantId(jwt), request.calendarId()));return ResponseEntity.ok(result);
    }
}
