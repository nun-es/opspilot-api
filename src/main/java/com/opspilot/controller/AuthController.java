package com.opspilot.controller;

import com.opspilot.dto.request.ActivateAccountRequest;
import com.opspilot.dto.request.LoginRequest;
import com.opspilot.dto.response.LoginResponse;
import com.opspilot.dto.response.MeResponse;
import com.opspilot.security.AuthenticationUser;
import com.opspilot.service.AuthService;
import com.opspilot.service.UserInvitationService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final UserInvitationService userInvitationService;

    public AuthController(AuthService authService, UserInvitationService userInvitationService) {
        this.authService = authService;
        this.userInvitationService = userInvitationService;
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        LoginResponse response = authService.login(request);

        return ResponseEntity.ok(response);
    }

    @GetMapping("/me")
    public ResponseEntity<MeResponse> me(@AuthenticationPrincipal AuthenticationUser authenticationUser) {
        return ResponseEntity.ok(authService.me(authenticationUser.getUser()));
    }

    @PostMapping("/activate")
    public ResponseEntity<Void> activate(@Valid @RequestBody ActivateAccountRequest request) {
        userInvitationService.activateAccount(request.token(), request.password());

        return ResponseEntity.noContent().build();
    }
}
