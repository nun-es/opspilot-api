package com.opspilot.controller;

import com.opspilot.dto.request.ManagedServiceRequest;
import com.opspilot.dto.request.ManagedServiceStatusRequest;
import com.opspilot.dto.response.ManagedServiceResponse;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.ManagedServiceService;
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
@RequestMapping("/api/v1/services")
@Tag(name = "Managed Services")
@SecurityRequirement(name = "bearerAuth")
public class ManagedServiceController {

    private final ManagedServiceService managedServiceService;

    public ManagedServiceController(
            ManagedServiceService managedServiceService
    ) {
        this.managedServiceService = managedServiceService;
    }

    @PostMapping
    @Operation(summary = "Create managed service")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Managed service created"),
            @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound"),
            @ApiResponse(responseCode = "409", ref = "#/components/responses/Conflict")
    })
    public ResponseEntity<ManagedServiceResponse> create(
            @Valid @RequestBody ManagedServiceRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        ManagedServiceResponse response =
                managedServiceService.createManagedService(
                        request,
                        tenantId
                );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    @GetMapping
    @Operation(summary = "List managed services", description = "Lists managed services from the authenticated user's organization.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Managed services returned"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<List<ManagedServiceResponse>> findAll(
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        List<ManagedServiceResponse> responses =
                managedServiceService.findAllManagedService(tenantId);

        return ResponseEntity.ok(responses);
    }

    @GetMapping("/{serviceId}")
    @Operation(summary = "Get managed service")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Managed service returned"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<ManagedServiceResponse> findById(
            @Parameter(description = "Managed service identifier") @PathVariable UUID serviceId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        ManagedServiceResponse response =
                managedServiceService.findManagedServiceById(
                        serviceId,
                        tenantId
                );

        return ResponseEntity.ok(response);
    }

    @PutMapping("/{serviceId}")
    @Operation(summary = "Update managed service")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Managed service updated"),
            @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound"),
            @ApiResponse(responseCode = "409", ref = "#/components/responses/Conflict")
    })
    public ResponseEntity<ManagedServiceResponse> update(
            @Parameter(description = "Managed service identifier") @PathVariable UUID serviceId,
            @Valid @RequestBody ManagedServiceRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        ManagedServiceResponse response =
                managedServiceService.updateManagedService(
                        serviceId,
                        tenantId,
                        request
                );

        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{serviceId}/status")
    @Operation(summary = "Update managed service status")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Managed service status updated"),
            @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<ManagedServiceResponse> updateStatus(
            @Parameter(description = "Managed service identifier") @PathVariable UUID serviceId,
            @Valid @RequestBody ManagedServiceStatusRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        ManagedServiceResponse response = managedServiceService.updateManagedServiceStatus(
                serviceId,
                tenantId,
                request.status()
        );

        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{serviceId}")
    @Operation(summary = "Delete managed service")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Managed service deleted"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<Void> delete(
            @Parameter(description = "Managed service identifier") @PathVariable UUID serviceId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        managedServiceService.deleteManagedService(
                serviceId,
                tenantId
        );

        return ResponseEntity.noContent().build();
    }
}
