package com.opspilot.service;

import com.opspilot.dto.request.LoginRequest;
import com.opspilot.dto.response.LoginResponse;
import com.opspilot.dto.response.MeResponse;
import com.opspilot.exception.UserNotFoundException;
import com.opspilot.mapper.AuthMapper;
import com.opspilot.model.User;
import com.opspilot.repository.UserRepository;
import com.opspilot.security.jwt.JwtService;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final JwtService jwtService;
    private final AuthMapper authMapper;

    public AuthService(AuthenticationManager authenticationManager, UserRepository userRepository, JwtService jwtService, AuthMapper authMapper) {
        this.authenticationManager = authenticationManager;
        this.userRepository = userRepository;
        this.jwtService = jwtService;
        this.authMapper = authMapper;
    }

    public LoginResponse login(LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(request.email(), request.password()));

        String token = jwtService.generateToken(authentication);

        return new LoginResponse(token);
    }

    @Transactional(readOnly = true)
    public MeResponse me(UUID userId, UUID tenantId) {
        User user = userRepository.findByIdAndTenantId(userId, tenantId).orElseThrow(UserNotFoundException::new);
        return authMapper.toMeResponse(user);
    }
}
