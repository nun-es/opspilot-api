package com.opspilot.service;

import com.opspilot.dto.request.UserRequest;
import com.opspilot.dto.response.UserResponse;
import com.opspilot.enums.UserStatus;
import com.opspilot.mapper.UserMapper;
import com.opspilot.model.Role;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import com.opspilot.model.UserRole;
import com.opspilot.repository.RoleRepository;
import com.opspilot.repository.TenantRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.repository.UserRoleRepository;
import com.opspilot.util.EmailNormalizer;
import jakarta.transaction.Transactional;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final RoleRepository roleRepository;
    private final TenantRepository tenantRepository;
    private final UserRoleRepository userRoleRepository;

    public UserService(UserRepository userRepository, UserMapper userMapper, RoleRepository roleRepository, TenantRepository tenantRepository, UserRoleRepository userRoleRepository) {
        this.userRepository = userRepository;
        this.userMapper = userMapper;
        this.roleRepository = roleRepository;
        this.tenantRepository = tenantRepository;
        this.userRoleRepository = userRoleRepository;
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public UserResponse createUser(UserRequest userRequest, UUID tenantID) {
        String emailNormalized = EmailNormalizer.normalize(userRequest.email());
        Tenant tenant = tenantRepository.findById(tenantID).orElseThrow(() -> new IllegalStateException("Tenant not found"));
        Role role = roleRepository.findByName(userRequest.roleName()).orElseThrow(() -> new IllegalStateException("Role not found"));

        User userCreated = userRepository.save(new User(tenant, userRequest.name(), emailNormalized, UserStatus.INVITED));

        userRoleRepository.save(new UserRole(userCreated, role));

        return userMapper.toResponse(userCreated);

    }
}
