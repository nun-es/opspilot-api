package com.opspilot.service;

import com.opspilot.dto.request.ManagedServiceRequest;
import com.opspilot.dto.response.ManagedServiceResponse;
import com.opspilot.enums.ServiceStatus;
import com.opspilot.exception.ManagedServiceAlreadyExistsException;
import com.opspilot.exception.ManagedServiceNotFoundException;
import com.opspilot.exception.TenantNotFoundException;
import com.opspilot.mapper.ManagedServiceMapper;
import com.opspilot.model.ManagedService;
import com.opspilot.model.Tenant;
import com.opspilot.repository.ManagedServiceRepository;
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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ManagedServiceServiceTest {

    @Mock
    private ManagedServiceRepository managedServiceRepository;
    @Mock
    private TenantRepository tenantRepository;
    @Mock
    private ManagedServiceMapper managedServiceMapper;

    private ManagedServiceService managedServiceService;

    @BeforeEach
    void setUp() {
        managedServiceService = new ManagedServiceService(
                managedServiceRepository,
                tenantRepository,
                managedServiceMapper
        );
    }

    @Test
    void shouldCreateActiveManagedServiceInsideAuthenticatedTenant() {
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = new Tenant("Tenant A", "tenant-a");
        ManagedServiceRequest request = new ManagedServiceRequest("Payments", "Payment processing");
        ManagedServiceResponse expected = response("Payments", "Payment processing", ServiceStatus.ACTIVE);
        when(managedServiceRepository.existsByNameAndTenantId(request.name(), tenantId)).thenReturn(false);
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(managedServiceRepository.save(any(ManagedService.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(managedServiceMapper.toResponse(any(ManagedService.class))).thenReturn(expected);

        ManagedServiceResponse actual = managedServiceService.createManagedService(request, tenantId);

        assertSame(expected, actual);
        ArgumentCaptor<ManagedService> captor = ArgumentCaptor.forClass(ManagedService.class);
        verify(managedServiceRepository).save(captor.capture());
        assertSame(tenant, captor.getValue().getTenant());
        assertEquals("Payments", captor.getValue().getName());
        assertEquals("Payment processing", captor.getValue().getDescription());
        assertEquals(ServiceStatus.ACTIVE, captor.getValue().getStatus());
    }

    @Test
    void shouldRejectDuplicateNameWithoutWriting() {
        UUID tenantId = UUID.randomUUID();
        ManagedServiceRequest request = new ManagedServiceRequest("Payments", null);
        when(managedServiceRepository.existsByNameAndTenantId(request.name(), tenantId)).thenReturn(true);

        assertThrows(ManagedServiceAlreadyExistsException.class,
                () -> managedServiceService.createManagedService(request, tenantId));

        verifyNoInteractions(tenantRepository, managedServiceMapper);
        verify(managedServiceRepository, never()).save(any());
    }

    @Test
    void shouldRejectCreationForUnknownTenant() {
        UUID tenantId = UUID.randomUUID();
        ManagedServiceRequest request = new ManagedServiceRequest("Payments", null);
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.empty());

        assertThrows(TenantNotFoundException.class,
                () -> managedServiceService.createManagedService(request, tenantId));

        verify(managedServiceRepository, never()).save(any());
        verifyNoInteractions(managedServiceMapper);
    }

    @Test
    void shouldListOnlyManagedServicesFromRequestedTenant() {
        UUID tenantId = UUID.randomUUID();
        List<ManagedService> services = List.of(mock(ManagedService.class), mock(ManagedService.class));
        List<ManagedServiceResponse> expected = List.of(
                response("Payments", null, ServiceStatus.ACTIVE),
                response("Orders", null, ServiceStatus.MAINTENANCE)
        );
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(mock(Tenant.class)));
        when(managedServiceRepository.findAllByTenantId(tenantId)).thenReturn(services);
        when(managedServiceMapper.toResponseList(services)).thenReturn(expected);

        assertSame(expected, managedServiceService.findAllManagedService(tenantId));
        verify(managedServiceRepository).findAllByTenantId(tenantId);
    }

    @Test
    void shouldRejectListingForUnknownTenant() {
        UUID tenantId = UUID.randomUUID();
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.empty());

        assertThrows(TenantNotFoundException.class,
                () -> managedServiceService.findAllManagedService(tenantId));

        verify(managedServiceRepository, never()).findAllByTenantId(any());
        verifyNoInteractions(managedServiceMapper);
    }

    @Test
    void shouldFindManagedServiceOnlyInsideRequestedTenant() {
        UUID serviceId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        ManagedService service = mock(ManagedService.class);
        ManagedServiceResponse expected = response("Payments", null, ServiceStatus.ACTIVE);
        when(managedServiceRepository.findByIdAndTenantId(serviceId, tenantId)).thenReturn(Optional.of(service));
        when(managedServiceMapper.toResponse(service)).thenReturn(expected);

        assertSame(expected, managedServiceService.findManagedServiceById(serviceId, tenantId));
    }

    @Test
    void shouldHideManagedServiceOutsideRequestedTenant() {
        UUID serviceId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        when(managedServiceRepository.findByIdAndTenantId(serviceId, tenantId)).thenReturn(Optional.empty());

        assertThrows(ManagedServiceNotFoundException.class,
                () -> managedServiceService.findManagedServiceById(serviceId, tenantId));

        verifyNoInteractions(managedServiceMapper);
    }

    @Test
    void shouldUpdateNameAndDescription() {
        UUID serviceId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        ManagedService service = new ManagedService(mock(Tenant.class), "Old", "Old description");
        ManagedServiceRequest request = new ManagedServiceRequest("New", "New description");
        ManagedServiceResponse expected = response("New", "New description", ServiceStatus.ACTIVE);
        when(managedServiceRepository.findByIdAndTenantId(serviceId, tenantId)).thenReturn(Optional.of(service));
        when(managedServiceRepository.existsByNameAndTenantIdAndIdNot("New", tenantId, serviceId)).thenReturn(false);
        when(managedServiceMapper.toResponse(service)).thenReturn(expected);

        assertSame(expected, managedServiceService.updateManagedService(serviceId, tenantId, request));
        assertEquals("New", service.getName());
        assertEquals("New description", service.getDescription());
    }

    @Test
    void shouldRejectUpdateToNameUsedByAnotherManagedService() {
        UUID serviceId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        ManagedService service = new ManagedService(mock(Tenant.class), "Old", null);
        ManagedServiceRequest request = new ManagedServiceRequest("Existing", null);
        when(managedServiceRepository.findByIdAndTenantId(serviceId, tenantId)).thenReturn(Optional.of(service));
        when(managedServiceRepository.existsByNameAndTenantIdAndIdNot("Existing", tenantId, serviceId)).thenReturn(true);

        assertThrows(ManagedServiceAlreadyExistsException.class,
                () -> managedServiceService.updateManagedService(serviceId, tenantId, request));

        assertEquals("Old", service.getName());
        verifyNoInteractions(managedServiceMapper);
    }

    @Test
    void shouldUpdateManagedServiceStatus() {
        UUID serviceId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        ManagedService service = new ManagedService(mock(Tenant.class), "Payments", null);
        ManagedServiceResponse expected = response("Payments", null, ServiceStatus.MAINTENANCE);
        when(managedServiceRepository.findByIdAndTenantId(serviceId, tenantId)).thenReturn(Optional.of(service));
        when(managedServiceMapper.toResponse(service)).thenReturn(expected);

        assertSame(expected, managedServiceService.updateManagedServiceStatus(
                serviceId, tenantId, ServiceStatus.MAINTENANCE
        ));
        assertEquals(ServiceStatus.MAINTENANCE, service.getStatus());
        assertNotNull(service.getUpdatedAt());
    }

    @Test
    void shouldRejectStatusUpdateForUnknownOrForeignManagedService() {
        UUID serviceId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        when(managedServiceRepository.findByIdAndTenantId(serviceId, tenantId)).thenReturn(Optional.empty());

        assertThrows(ManagedServiceNotFoundException.class,
                () -> managedServiceService.updateManagedServiceStatus(
                        serviceId, tenantId, ServiceStatus.INACTIVE
                ));

        verifyNoInteractions(managedServiceMapper);
    }

    @Test
    void shouldDeleteManagedServiceInsideRequestedTenant() {
        UUID serviceId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        ManagedService service = mock(ManagedService.class);
        when(managedServiceRepository.findByIdAndTenantId(serviceId, tenantId)).thenReturn(Optional.of(service));

        managedServiceService.deleteManagedService(serviceId, tenantId);

        verify(managedServiceRepository).delete(service);
    }

    @Test
    void shouldNotDeleteUnknownOrForeignManagedService() {
        UUID serviceId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        when(managedServiceRepository.findByIdAndTenantId(serviceId, tenantId)).thenReturn(Optional.empty());

        assertThrows(ManagedServiceNotFoundException.class,
                () -> managedServiceService.deleteManagedService(serviceId, tenantId));

        verify(managedServiceRepository, never()).delete(any());
    }

    private ManagedServiceResponse response(String name, String description, ServiceStatus status) {
        return new ManagedServiceResponse(
                UUID.randomUUID(), name, description, status, Instant.now(), Instant.now()
        );
    }
}
