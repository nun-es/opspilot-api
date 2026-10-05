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
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class ManagedServiceService {

    private final ManagedServiceRepository managedServiceRepository;
    private final TenantRepository tenantRepository;
    private final ManagedServiceMapper managedServiceMapper;

    public ManagedServiceService(ManagedServiceRepository managedServiceRepository, TenantRepository tenantRepository, ManagedServiceMapper managedServiceMapper) {
        this.managedServiceRepository = managedServiceRepository;
        this.tenantRepository = tenantRepository;
        this.managedServiceMapper = managedServiceMapper;
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ManagedServiceResponse createManagedService(ManagedServiceRequest managedServiceRequest, UUID tenantId) {
        if (managedServiceRepository.existsByNameAndTenantId(managedServiceRequest.name(), tenantId)) {
            throw new ManagedServiceAlreadyExistsException();
        }
        Tenant tenant = tenantRepository.findById(tenantId).orElseThrow(TenantNotFoundException::new);

        ManagedService managedServiceCreated = managedServiceRepository.save(new ManagedService(tenant, managedServiceRequest.name(), managedServiceRequest.description()));

        return managedServiceMapper.toResponse(managedServiceCreated);
    }

    public List<ManagedServiceResponse> findAllManagedService(UUID tenantId) {
        tenantRepository.findById(tenantId).orElseThrow(TenantNotFoundException::new);

        List<ManagedService> responses = managedServiceRepository.findAllByTenantId(tenantId);

        return managedServiceMapper.toResponseList(responses);
    }

    public ManagedServiceResponse findManagedServiceById(UUID id, UUID tenantId) {
        ManagedService response = managedServiceRepository.findByIdAndTenantId(id, tenantId).orElseThrow(ManagedServiceNotFoundException::new);

        return managedServiceMapper.toResponse(response);
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Transactional
    public ManagedServiceResponse updateManagedService(UUID id, UUID tenantId, ManagedServiceRequest request) {
        ManagedService managedService = managedServiceRepository.findByIdAndTenantId(id, tenantId).orElseThrow(ManagedServiceNotFoundException::new);

        if (managedServiceRepository.existsByNameAndTenantIdAndIdNot(
                request.name(),
                tenantId,
                id
        )) {
            throw new ManagedServiceAlreadyExistsException();
        }

        managedService.update(request.name(), request.description());

        return managedServiceMapper.toResponse(managedService);
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Transactional
    public ManagedServiceResponse updateManagedServiceStatus(UUID id, UUID tenantId, ServiceStatus status) {
        ManagedService managedService = managedServiceRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(ManagedServiceNotFoundException::new);

        managedService.updateStatus(status);

        return managedServiceMapper.toResponse(managedService);
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public void deleteManagedService(UUID id, UUID tenantId) {
        ManagedService managedService = managedServiceRepository.findByIdAndTenantId(id, tenantId).orElseThrow(ManagedServiceNotFoundException::new);

        managedServiceRepository.delete(managedService);
    }
}
