package com.opspilot.service;

import com.opspilot.mapper.OrganizationMapper;
import com.opspilot.repository.RoleRepository;
import com.opspilot.repository.TenantRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.repository.UserRoleRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class OrganizationService {

    private final OrganizationMapper organizationMapper;
    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;
    private final RoleRepository roleRepository;
    private final UserRoleRepository userRoleRepository;
    private final PasswordEncoder passwordEncoder;

    public OrganizationService(OrganizationMapper organizationMapper,
                               UserRepository userRepository,
                               TenantRepository tenantRepository,
                               RoleRepository roleRepository,
                               UserRoleRepository userRoleRepository,
                               PasswordEncoder passwordEncoder) {
        this.organizationMapper = organizationMapper;
        this.userRepository = userRepository;
        this.tenantRepository = tenantRepository;
        this.roleRepository = roleRepository;
        this.userRoleRepository = userRoleRepository;
        this.passwordEncoder = passwordEncoder;
    }


}
