package com.opspilot.service;

import com.opspilot.dto.request.CreateOrganizationRequest;
import com.opspilot.dto.response.CreateOrganizationResponse;
import com.opspilot.dto.request.UpdateOrganizationRequest;
import com.opspilot.dto.response.TenantResponse;
import com.opspilot.enums.RoleName;
import com.opspilot.exception.OrganizationAlreadyExistsException;
import com.opspilot.mapper.OrganizationMapper;
import com.opspilot.mapper.TenantMapper;
import com.opspilot.model.Role;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import com.opspilot.repository.RoleRepository;
import com.opspilot.repository.TenantRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.repository.UserRoleRepository;
import com.opspilot.testdata.OrganizationTestData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.UUID;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrganizationServiceTest {

    @Mock
    private OrganizationMapper organizationMapper;

    @Mock
    private TenantMapper tenantMapper;

    @Mock
    private TenantRepository tenantRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private RoleRepository roleRepository;

    @Mock
    private UserRoleRepository userRoleRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private OrganizationService organizationService;

    @Test
    void shouldCreateOrganizationWithAdminUser() {
        // Arrange
        CreateOrganizationRequest request = OrganizationTestData.validRequest();
        CreateOrganizationResponse expectedResponse = OrganizationTestData.validResponse();

        Role adminRole = mock(Role.class);

        when(roleRepository.findByName(RoleName.ADMIN))
                .thenReturn(Optional.of(adminRole));

        when(tenantRepository.save(any(Tenant.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        when(userRepository.save(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        when(passwordEncoder.encode(request.adminPassword()))
                .thenReturn("hashed-password");

        when(organizationMapper.toResponse(
                any(Tenant.class),
                any(User.class)
        )).thenReturn(expectedResponse);

        // Act
        CreateOrganizationResponse response = organizationService.createOrganization(request);

        // Assert
        assertSame(expectedResponse, response);
    }

    @Test
    void shouldThrowWhenOrganizationAlreadyExists() {
        CreateOrganizationRequest request =
                OrganizationTestData.validRequest();

        when(tenantRepository.existsBySlug("nunes-tecnologia"))
                .thenReturn(true);

        // Act
        OrganizationAlreadyExistsException exception =
                assertThrows(
                        OrganizationAlreadyExistsException.class,
                        () -> organizationService.createOrganization(request)
                );

        // Assert
        assertEquals(
                "Organization already exists",
                exception.getMessage()
        );

        verify(tenantRepository, never())
                .save(any(Tenant.class));
    }

    @Test
    void shouldThrowWhenAdminRoleDoesNotExist() {
        // Arrange
        CreateOrganizationRequest request =
                OrganizationTestData.validRequest();

        when(tenantRepository.existsBySlug(any()))
                .thenReturn(false);

        when(tenantRepository.save(any(Tenant.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        when(userRepository.save(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        when(roleRepository.findByName(RoleName.ADMIN))
                .thenReturn(Optional.empty());

        // Act
        IllegalStateException exception =
                assertThrows(
                        IllegalStateException.class,
                        () -> organizationService.createOrganization(request)
                );

        // Assert
        assertEquals(
                "Admin role not found",
                exception.getMessage()
        );
    }

    @Test
    void shouldReadAndRenameOnlyJwtTenantWithoutChangingImmutableFields() {
        UUID tenantId = UUID.randomUUID();
        UUID otherTenantId = UUID.randomUUID();
        Tenant tenant = new Tenant("Old name", "fixed-slug");
        TenantResponse response = new TenantResponse(tenantId, "New name", "fixed-slug", Instant.now(), Instant.now());
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(tenantRepository.saveAndFlush(tenant)).thenReturn(tenant);
        when(tenantMapper.toResponse(tenant)).thenReturn(response);

        assertSame(response, organizationService.findCurrent(tenantId));
        assertSame(response, organizationService.updateCurrent(tenantId, new UpdateOrganizationRequest("  New name  ")));
        assertEquals("New name", tenant.getName());
        assertEquals("fixed-slug", tenant.getSlug());
        verify(tenantRepository, never()).findById(otherTenantId);
        verify(tenantRepository).saveAndFlush(tenant);
    }

    @Test
    void shouldRejectUnknownTenant() {
        UUID tenantId = UUID.randomUUID();
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.empty());
        assertThrows(com.opspilot.exception.TenantNotFoundException.class,
                () -> organizationService.updateCurrent(tenantId, new UpdateOrganizationRequest("New name")));
        verify(tenantRepository, never()).saveAndFlush(any(Tenant.class));
    }
}
