package com.opspilot.controller;

import com.opspilot.dto.request.ActivateAccountRequest;
import com.opspilot.dto.request.LoginRequest;
import com.opspilot.dto.response.LoginResponse;
import com.opspilot.dto.response.MeResponse;
import com.opspilot.security.AuthenticationUser;
import com.opspilot.service.AuthService;
import com.opspilot.service.UserInvitationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication")
public class AuthController {

    private final AuthService authService;
    private final UserInvitationService userInvitationService;

    public AuthController(AuthService authService, UserInvitationService userInvitationService) {
        this.authService = authService;
        this.userInvitationService = userInvitationService;
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate user", description = "Validates the credentials and returns a JWT.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Authentication successful"),
            @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest"),
            @ApiResponse(responseCode = "500", ref = "#/components/responses/AuthenticationFailure")
    })
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        LoginResponse response = authService.login(request);

        return ResponseEntity.ok(response);
    }

    @GetMapping("/me")
    @Operation(summary = "Get authenticated user")
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Authenticated user details"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized")
    })
    public ResponseEntity<MeResponse> me(@AuthenticationPrincipal AuthenticationUser authenticationUser) {
        return ResponseEntity.ok(authService.me(authenticationUser.getUser()));
    }

    @PostMapping("/activate")
    @Operation(summary = "Activate invited account", description = "Sets the password using an invitation token.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Account activated"),
            @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest"),
            @ApiResponse(responseCode = "500", ref = "#/components/responses/ActivationFailure")
    })
    public ResponseEntity<Void> activate(@Valid @RequestBody ActivateAccountRequest request) {
        userInvitationService.activateAccount(request.token(), request.password());

        return ResponseEntity.noContent().build();
    }
}
