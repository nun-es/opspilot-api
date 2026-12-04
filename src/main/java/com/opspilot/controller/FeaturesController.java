package com.opspilot.controller;

import com.opspilot.dto.response.FeaturesResponse;
import com.opspilot.storage.s3.S3Properties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/features")
@Tag(name = "Features")
@SecurityRequirement(name = "bearerAuth")
@RequiredArgsConstructor
public class FeaturesController {

    private final S3Properties s3Properties;

    @GetMapping
    @Operation(
            summary = "Get enabled features",
            description = "Returns which optional features are enabled in this deployment, "
                    + "so clients can hide the ones that are unavailable."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Enabled features returned"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized")
    })
    public ResponseEntity<FeaturesResponse> findEnabled() {
        return ResponseEntity.ok(new FeaturesResponse(s3Properties.enabled()));
    }
}
