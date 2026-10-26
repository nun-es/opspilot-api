package com.opspilot.service;

import com.opspilot.dto.request.UserRequest;
import com.opspilot.dto.response.UserResponse;
import com.opspilot.enums.UserStatus;
import com.opspilot.mapper.UserMapper;
import com.opspilot.messaging.event.UserInvitationEvent;
import com.opspilot.messaging.producer.UserInvitationProducer;
import com.opspilot.model.Role;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import com.opspilot.model.UserRole;
import com.opspilot.repository.RoleRepository;
import com.opspilot.repository.TenantRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.repository.UserRoleRepository;
import com.opspilot.util.EmailNormalizer;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.List;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final RoleRepository roleRepository;
    private final TenantRepository tenantRepository;
    private final UserRoleRepository userRoleRepository;
    private final UserInvitationProducer userInvitationProducer;
    private final UserInvitationService userInvitationService;

    public UserService(UserRepository userRepository, UserMapper userMapper, RoleRepository roleRepository, TenantRepository tenantRepository, UserRoleRepository userRoleRepository, UserInvitationProducer userInvitationProducer, UserInvitationService userInvitationService) {
        this.userRepository = userRepository;
        this.userMapper = userMapper;
        this.roleRepository = roleRepository;
        this.tenantRepository = tenantRepository;
        this.userRoleRepository = userRoleRepository;
        this.userInvitationProducer = userInvitationProducer;
        this.userInvitationService = userInvitationService;
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public UserResponse createUser(UserRequest userRequest, UUID tenantID) {
        String emailNormalized = EmailNormalizer.normalize(userRequest.email());
        Tenant tenant = tenantRepository.findById(tenantID).orElseThrow(() -> new IllegalStateException("Tenant not found"));
        Role role = roleRepository.findByName(userRequest.roleName()).orElseThrow(() -> new IllegalStateException("Role not found"));

        User userCreated = userRepository.save(new User(tenant, userRequest.name(), emailNormalized, UserStatus.INVITED));

        userRoleRepository.save(new UserRole(userCreated, role));

        String invitationToken = userInvitationService.createInvitation(userCreated);

        UserInvitationEvent event = new UserInvitationEvent(userCreated.getId(), userCreated.getName(), userCreated.getEmail(), invitationToken);

        userInvitationProducer.publish(event);

        return userMapper.toResponse(userCreated);

    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public List<UserResponse> findAllByTenant(UUID tenantId) {
        tenantRepository.findById(tenantId)
                .orElseThrow(() -> new IllegalStateException("Tenant not found"));

        return userMapper.toResponseList(
                userRepository.findAllByTenantIdOrderByNameAsc(tenantId)
        );
    }
}
