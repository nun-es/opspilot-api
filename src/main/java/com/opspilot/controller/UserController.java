package com.opspilot.controller;

import com.opspilot.dto.request.UserRequest;
import com.opspilot.dto.request.UpdateProfileRequest;
import com.opspilot.dto.request.ChangePasswordRequest;
import com.opspilot.dto.response.UserResponse;
import com.opspilot.dto.response.MeResponse;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.ProfileService;
import com.opspilot.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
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
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Users")
@SecurityRequirement(name = "bearerAuth")
public class UserController {

    private final UserService userService;
    private final ProfileService profileService;

    public UserController(UserService userService, ProfileService profileService) {
        this.userService = userService;
        this.profileService = profileService;
    }

    @PatchMapping("/me")
    @Operation(summary = "Update own profile name")
    public ResponseEntity<MeResponse> updateProfile(@Valid @RequestBody UpdateProfileRequest request,
                                                      @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(profileService.updateName(CurrentUser.getUserId(jwt), CurrentUser.getTenantId(jwt), request.name()));
    }

    @PostMapping("/me/change-password")
    @Operation(summary = "Change own password")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                               @AuthenticationPrincipal Jwt jwt) {
        profileService.changePassword(CurrentUser.getUserId(jwt), CurrentUser.getTenantId(jwt),
                request.currentPassword(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    @PostMapping
    @Operation(summary = "Invite user", description = "Creates an invited user in the authenticated administrator's organization.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "User invited"),
            @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden")
    })
    public ResponseEntity<UserResponse> createUser(@Valid @RequestBody UserRequest userRequest, @AuthenticationPrincipal Jwt jwt) {
        UUID tenantId = UUID.fromString(Objects.requireNonNull(jwt.getClaimAsString("tenantId")));

        UserResponse response = userService.createUser(userRequest, tenantId);

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    @Operation(summary = "List organization users", description = "Lists non-sensitive user data from the authenticated administrator's organization.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Users returned"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden")
    })
    public ResponseEntity<List<UserResponse>> findAll(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(userService.findAllByTenant(CurrentUser.getTenantId(jwt)));
    }
}
