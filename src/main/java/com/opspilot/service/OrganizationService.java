package com.opspilot.service;

import com.opspilot.dto.request.CreateOrganizationRequest;
import com.opspilot.dto.request.UpdateOrganizationRequest;
import com.opspilot.dto.response.CreateOrganizationResponse;
import com.opspilot.dto.response.TenantResponse;
import com.opspilot.enums.RoleName;
import com.opspilot.enums.UserStatus;
import com.opspilot.exception.OrganizationAlreadyExistsException;
import com.opspilot.exception.TenantNotFoundException;
import com.opspilot.mapper.OrganizationMapper;
import com.opspilot.mapper.TenantMapper;
import com.opspilot.model.Role;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import com.opspilot.model.UserRole;
import com.opspilot.repository.RoleRepository;
import com.opspilot.repository.TenantRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.repository.UserRoleRepository;
import com.opspilot.util.EmailNormalizer;
import com.opspilot.util.SlugGenerator;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class OrganizationService {

    private final OrganizationMapper organizationMapper;
    private final TenantMapper tenantMapper;
    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;
    private final RoleRepository roleRepository;
    private final UserRoleRepository userRoleRepository;
    private final PasswordEncoder passwordEncoder;

    public OrganizationService(OrganizationMapper organizationMapper,
                               TenantMapper tenantMapper,
                               UserRepository userRepository,
                               TenantRepository tenantRepository,
                               RoleRepository roleRepository,
                               UserRoleRepository userRoleRepository,
                               PasswordEncoder passwordEncoder) {
        this.organizationMapper = organizationMapper;
        this.tenantMapper = tenantMapper;
        this.userRepository = userRepository;
        this.tenantRepository = tenantRepository;
        this.roleRepository = roleRepository;
        this.userRoleRepository = userRoleRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public CreateOrganizationResponse createOrganization(CreateOrganizationRequest createOrganizationRequest) {
        String slug = SlugGenerator.generate(createOrganizationRequest.organizationName());
        if (tenantRepository.existsBySlug(slug)) {
            throw new OrganizationAlreadyExistsException(
                    "Organization already exists"
            );
        }
        String emailNormalized = EmailNormalizer.normalize(createOrganizationRequest.adminEmail());
        String passwordHash = passwordEncoder.encode(createOrganizationRequest.adminPassword());
        Tenant tenantCreated = tenantRepository.save(new Tenant(createOrganizationRequest.organizationName(), slug));
        User userCreated = userRepository.save(new User(tenantCreated, createOrganizationRequest.adminName(), emailNormalized, passwordHash, UserStatus.ACTIVE));
        Role adminRole = roleRepository.findByName(RoleName.ADMIN).orElseThrow(() -> new IllegalStateException("Admin role not found"));
        userRoleRepository.save(new UserRole(userCreated, adminRole));

        return organizationMapper.toResponse(tenantCreated, userCreated);
    }

    @Transactional(readOnly = true)
    public TenantResponse findCurrent(UUID tenantId) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(TenantNotFoundException::new);
        return tenantMapper.toResponse(tenant);
    }

    @Transactional
    public TenantResponse updateCurrent(UUID tenantId, UpdateOrganizationRequest request) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(TenantNotFoundException::new);
        tenant.rename(request.name());
        return tenantMapper.toResponse(tenantRepository.saveAndFlush(tenant));
    }


}
