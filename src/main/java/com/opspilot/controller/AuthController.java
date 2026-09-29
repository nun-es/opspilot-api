package com.opspilot.controller;

import com.opspilot.dto.request.LoginRequest;
import com.opspilot.dto.response.LoginResponse;
import com.opspilot.dto.response.MeResponse;
import com.opspilot.security.AuthenticationUser;
import com.opspilot.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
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
}
