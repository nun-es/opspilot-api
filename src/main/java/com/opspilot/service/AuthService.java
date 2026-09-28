package com.opspilot.service;

import com.opspilot.config.jwt.JwtService;
import com.opspilot.dto.request.LoginRequest;
import com.opspilot.dto.response.LoginResponse;
import com.opspilot.dto.response.MeResponse;
import com.opspilot.mapper.AuthMapper;
import com.opspilot.model.User;
import com.opspilot.repository.UserRepository;
import com.opspilot.util.EmailNormalizer;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final AuthMapper authMapper;

    public AuthService(AuthenticationManager authenticationManager, JwtService jwtService, UserRepository userRepository, AuthMapper authMapper) {
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.userRepository = userRepository;
        this.authMapper = authMapper;
    }

    public LoginResponse login(LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(request.email(), request.password()));

        String token = jwtService.generateToken(authentication);

        return new LoginResponse(token);
    }

    public MeResponse me(String email) {
        String normalizedEmail = EmailNormalizer.normalize(email);

        User user = userRepository.
                findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));

        return authMapper.toMeResponse(user);
    }
}
