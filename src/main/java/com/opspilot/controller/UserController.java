package com.opspilot.controller;

import com.opspilot.dto.request.UserRequest;
import com.opspilot.dto.response.UserResponse;
import com.opspilot.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping
    public ResponseEntity<UserResponse> createUser(@Valid @RequestBody UserRequest userRequest, @AuthenticationPrincipal Jwt jwt) {
        UUID tenantId = UUID.fromString(Objects.requireNonNull(jwt.getClaimAsString("tenantId")));

        UserResponse response = userService.createUser(userRequest, tenantId);

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
