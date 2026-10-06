package com.opspilot.service;

import com.opspilot.dto.request.SlaPolicyRequest;
import com.opspilot.dto.response.SlaPolicyResponse;
import com.opspilot.enums.TicketPriority;
import com.opspilot.exception.InvalidSlaPolicyException;
import com.opspilot.exception.ManagedServiceNotFoundException;
import com.opspilot.exception.SlaPolicyAlreadyExistsException;
import com.opspilot.exception.SlaPolicyNotFoundException;
import com.opspilot.exception.TenantNotFoundException;
import com.opspilot.mapper.SlaPolicyMapper;
import com.opspilot.model.ManagedService;
import com.opspilot.model.SlaPolicy;
import com.opspilot.model.Tenant;
import com.opspilot.repository.ManagedServiceRepository;
import com.opspilot.repository.SlaPolicyRepository;
import com.opspilot.repository.TenantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SlaPolicyServiceTest {

    @Mock
    private SlaPolicyRepository slaPolicyRepository;
    @Mock
    private ManagedServiceRepository managedServiceRepository;
    @Mock
    private TenantRepository tenantRepository;
    @Mock
    private SlaPolicyMapper slaPolicyMapper;

    private SlaPolicyService slaPolicyService;

    @BeforeEach
    void setUp() {
        slaPolicyService = new SlaPolicyService(
                slaPolicyRepository,
                managedServiceRepository,
                tenantRepository,
                slaPolicyMapper
        );
    }

    @Test
    void shouldCreateActiveSlaPolicyInsideRequestedTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID managedServiceId = UUID.randomUUID();
        Tenant tenant = new Tenant("Tenant A", "sla-tenant-a");
        ManagedService managedService = managedService(tenant, managedServiceId);
        SlaPolicyRequest request = request(
                managedServiceId, "Critical", TicketPriority.CRITICAL, 15, 240
        );
        SlaPolicyResponse expected = response(
                managedServiceId, "Critical", TicketPriority.CRITICAL, 15, 240, true
        );
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(managedServiceRepository.findByIdAndTenantId(managedServiceId, tenantId))
                .thenReturn(Optional.of(managedService));
        when(slaPolicyRepository.save(any(SlaPolicy.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(slaPolicyMapper.toResponse(any(SlaPolicy.class))).thenReturn(expected);

        SlaPolicyResponse actual = slaPolicyService.create(request, tenantId);

        assertSame(expected, actual);
        ArgumentCaptor<SlaPolicy> captor = ArgumentCaptor.forClass(SlaPolicy.class);
        verify(slaPolicyRepository).save(captor.capture());
        SlaPolicy created = captor.getValue();
        assertSame(tenant, created.getTenant());
        assertSame(managedService, created.getManagedService());
        assertEquals("Critical", created.getName());
        assertEquals(TicketPriority.CRITICAL, created.getPriority());
        assertEquals(15, created.getFirstResponseMinutes());
        assertEquals(240, created.getResolutionMinutes());
        assertTrue(created.isActive());
    }

    @Test
    void shouldRejectCreationForUnknownTenant() {
        UUID tenantId = UUID.randomUUID();
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.empty());

        assertThrows(TenantNotFoundException.class, () -> slaPolicyService.create(
                request(UUID.randomUUID(), "Critical", TicketPriority.CRITICAL, 15, 240), tenantId
        ));

        verify(slaPolicyRepository, never()).save(any());
        verifyNoInteractions(managedServiceRepository);
        verifyNoInteractions(slaPolicyMapper);
    }

    @Test
    void shouldRejectCreationForManagedServiceOutsideRequestedTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID managedServiceId = UUID.randomUUID();
        when(tenantRepository.findById(tenantId))
                .thenReturn(Optional.of(new Tenant("Tenant", "sla-foreign-service")));
        when(managedServiceRepository.findByIdAndTenantId(managedServiceId, tenantId))
                .thenReturn(Optional.empty());

        assertThrows(ManagedServiceNotFoundException.class, () -> slaPolicyService.create(
                request(managedServiceId, "Critical", TicketPriority.CRITICAL, 15, 240),
                tenantId
        ));

        verify(slaPolicyRepository, never()).save(any());
        verifyNoInteractions(slaPolicyMapper);
    }

    @Test
    void shouldRejectDuplicatePriorityForSameManagedService() {
        UUID tenantId = UUID.randomUUID();
        UUID managedServiceId = UUID.randomUUID();
        Tenant tenant = new Tenant("Tenant", "sla-duplicate");
        ManagedService managedService = org.mockito.Mockito.mock(ManagedService.class);
        SlaPolicyRequest request = request(
                managedServiceId, "Critical", TicketPriority.CRITICAL, 15, 240
        );
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(managedServiceRepository.findByIdAndTenantId(managedServiceId, tenantId))
                .thenReturn(Optional.of(managedService));
        when(slaPolicyRepository.existsByTenantIdAndManagedServiceIdAndPriority(
                tenantId, managedServiceId, TicketPriority.CRITICAL
        )).thenReturn(true);

        assertThrows(SlaPolicyAlreadyExistsException.class,
                () -> slaPolicyService.create(request, tenantId));

        verify(slaPolicyRepository, never()).save(any());
        verifyNoInteractions(slaPolicyMapper);
    }

    @Test
    void shouldListOnlySlaPoliciesFromRequestedTenant() {
        UUID tenantId = UUID.randomUUID();
        List<SlaPolicy> policies = List.of(mockPolicy(), mockPolicy());
        List<SlaPolicyResponse> expected = List.of(
                response(UUID.randomUUID(), "High", TicketPriority.HIGH, 30, 480, true),
                response(UUID.randomUUID(), "Low", TicketPriority.LOW, 120, 1440, true)
        );
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(new Tenant("Tenant", "sla-list")));
        when(slaPolicyRepository.findAllByTenantId(tenantId)).thenReturn(policies);
        when(slaPolicyMapper.toResponseList(policies)).thenReturn(expected);

        assertSame(expected, slaPolicyService.findAllByTenant(tenantId));
        verify(slaPolicyRepository).findAllByTenantId(tenantId);
    }

    @Test
    void shouldRejectListingForUnknownTenant() {
        UUID tenantId = UUID.randomUUID();
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.empty());

        assertThrows(TenantNotFoundException.class,
                () -> slaPolicyService.findAllByTenant(tenantId));

        verify(slaPolicyRepository, never()).findAllByTenantId(any());
        verifyNoInteractions(slaPolicyMapper);
    }

    @Test
    void shouldFindSlaPolicyOnlyInsideRequestedTenant() {
        UUID policyId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        SlaPolicy policy = mockPolicy();
        SlaPolicyResponse expected = response(
                UUID.randomUUID(), "High", TicketPriority.HIGH, 30, 480, true
        );
        when(slaPolicyRepository.findByIdAndTenantId(policyId, tenantId))
                .thenReturn(Optional.of(policy));
        when(slaPolicyMapper.toResponse(policy)).thenReturn(expected);

        assertSame(expected, slaPolicyService.findById(policyId, tenantId));
    }

    @Test
    void shouldHideSlaPolicyOutsideRequestedTenant() {
        UUID policyId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        when(slaPolicyRepository.findByIdAndTenantId(policyId, tenantId))
                .thenReturn(Optional.empty());

        assertThrows(SlaPolicyNotFoundException.class,
                () -> slaPolicyService.findById(policyId, tenantId));

        verifyNoInteractions(slaPolicyMapper);
    }

    @Test
    void shouldUpdateSlaPolicyAndPreserveActiveState() {
        UUID policyId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID managedServiceId = UUID.randomUUID();
        Tenant tenant = new Tenant("Tenant", "sla-update");
        SlaPolicy policy = new SlaPolicy(
                tenant,
                managedService(tenant, managedServiceId),
                "Old",
                TicketPriority.LOW,
                120,
                1440
        );
        policy.deactivate();
        SlaPolicyRequest request = request(
                managedServiceId, "Urgent", TicketPriority.CRITICAL, 10, 120
        );
        SlaPolicyResponse expected = response(
                managedServiceId, "Urgent", TicketPriority.CRITICAL, 10, 120, false
        );
        when(slaPolicyRepository.findByIdAndTenantId(policyId, tenantId))
                .thenReturn(Optional.of(policy));
        when(slaPolicyMapper.toResponse(policy)).thenReturn(expected);

        assertSame(expected, slaPolicyService.update(policyId, tenantId, request));
        assertEquals("Urgent", policy.getName());
        assertEquals(TicketPriority.CRITICAL, policy.getPriority());
        assertEquals(10, policy.getFirstResponseMinutes());
        assertEquals(120, policy.getResolutionMinutes());
        assertFalse(policy.isActive());
        assertNotNull(policy.getUpdatedAt());
    }

    @Test
    void shouldRejectResolutionShorterThanFirstResponseWithoutPartialUpdate() {
        UUID policyId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID managedServiceId = UUID.randomUUID();
        Tenant tenant = new Tenant("Tenant", "sla-invalid-update");
        SlaPolicy policy = new SlaPolicy(
                tenant,
                managedService(tenant, managedServiceId),
                "Original",
                TicketPriority.HIGH,
                30,
                240
        );
        when(slaPolicyRepository.findByIdAndTenantId(policyId, tenantId))
                .thenReturn(Optional.of(policy));

        assertThrows(InvalidSlaPolicyException.class, () -> slaPolicyService.update(
                policyId,
                tenantId,
                request(managedServiceId, "Invalid", TicketPriority.CRITICAL, 120, 60)
        ));

        assertEquals("Original", policy.getName());
        assertEquals(TicketPriority.HIGH, policy.getPriority());
        assertEquals(30, policy.getFirstResponseMinutes());
        assertEquals(240, policy.getResolutionMinutes());
        verifyNoInteractions(slaPolicyMapper);
    }

    @Test
    void shouldNotMoveSlaPolicyToAnotherManagedService() {
        UUID policyId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID currentServiceId = UUID.randomUUID();
        Tenant tenant = new Tenant("Tenant", "sla-immutable-service");
        SlaPolicy policy = new SlaPolicy(
                tenant,
                managedService(tenant, currentServiceId),
                "High",
                TicketPriority.HIGH,
                30,
                240
        );
        when(slaPolicyRepository.findByIdAndTenantId(policyId, tenantId))
                .thenReturn(Optional.of(policy));

        assertThrows(InvalidSlaPolicyException.class, () -> slaPolicyService.update(
                policyId,
                tenantId,
                request(UUID.randomUUID(), "High", TicketPriority.HIGH, 30, 240)
        ));

        verify(slaPolicyRepository, never())
                .existsByTenantIdAndManagedServiceIdAndPriorityAndIdNot(any(), any(), any(), any());
        verifyNoInteractions(slaPolicyMapper);
    }

    @Test
    void shouldRejectDuplicatePriorityWhenUpdatingPolicy() {
        UUID policyId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID managedServiceId = UUID.randomUUID();
        Tenant tenant = new Tenant("Tenant", "sla-update-duplicate");
        SlaPolicy policy = new SlaPolicy(
                tenant,
                managedService(tenant, managedServiceId),
                "Medium",
                TicketPriority.MEDIUM,
                60,
                480
        );
        when(slaPolicyRepository.findByIdAndTenantId(policyId, tenantId))
                .thenReturn(Optional.of(policy));
        when(slaPolicyRepository.existsByTenantIdAndManagedServiceIdAndPriorityAndIdNot(
                tenantId, managedServiceId, TicketPriority.HIGH, policyId
        )).thenReturn(true);

        assertThrows(SlaPolicyAlreadyExistsException.class, () -> slaPolicyService.update(
                policyId,
                tenantId,
                request(managedServiceId, "High", TicketPriority.HIGH, 30, 240)
        ));

        assertEquals(TicketPriority.MEDIUM, policy.getPriority());
        verifyNoInteractions(slaPolicyMapper);
    }

    @Test
    void shouldDeleteSlaPolicyInsideRequestedTenant() {
        UUID policyId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        SlaPolicy policy = mockPolicy();
        when(slaPolicyRepository.findByIdAndTenantId(policyId, tenantId))
                .thenReturn(Optional.of(policy));

        slaPolicyService.delete(policyId, tenantId);

        verify(slaPolicyRepository).delete(policy);
    }

    @Test
    void shouldNotDeleteUnknownOrForeignSlaPolicy() {
        UUID policyId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        when(slaPolicyRepository.findByIdAndTenantId(policyId, tenantId))
                .thenReturn(Optional.empty());

        assertThrows(SlaPolicyNotFoundException.class,
                () -> slaPolicyService.delete(policyId, tenantId));

        verify(slaPolicyRepository, never()).delete(any());
    }

    private SlaPolicy mockPolicy() {
        return org.mockito.Mockito.mock(SlaPolicy.class);
    }

    private SlaPolicyRequest request(
            UUID managedServiceId,
            String name,
            TicketPriority priority,
            int firstResponseMinutes,
            int resolutionMinutes
    ) {
        return new SlaPolicyRequest(
                managedServiceId, name, priority, firstResponseMinutes, resolutionMinutes
        );
    }

    private SlaPolicyResponse response(
            UUID managedServiceId,
            String name,
            TicketPriority priority,
            int firstResponseMinutes,
            int resolutionMinutes,
            boolean active
    ) {
        return new SlaPolicyResponse(
                UUID.randomUUID(),
                managedServiceId,
                name,
                priority,
                firstResponseMinutes,
                resolutionMinutes,
                active,
                Instant.now(),
                Instant.now()
        );
    }

    private ManagedService managedService(Tenant tenant, UUID managedServiceId) {
        ManagedService managedService = org.mockito.Mockito.mock(ManagedService.class);
        when(managedService.getId()).thenReturn(managedServiceId);
        when(managedService.getTenant()).thenReturn(tenant);
        return managedService;
    }
}
