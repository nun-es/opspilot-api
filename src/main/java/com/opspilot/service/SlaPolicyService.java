package com.opspilot.service;

import com.opspilot.dto.request.SlaPolicyRequest;
import com.opspilot.dto.response.SlaPolicyResponse;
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
import com.opspilot.repository.BusinessCalendarRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class SlaPolicyService {

    private final SlaPolicyRepository slaPolicyRepository;
    private final ManagedServiceRepository managedServiceRepository;
    private final TenantRepository tenantRepository;
    private final SlaPolicyMapper slaPolicyMapper;
    private final BusinessCalendarRepository businessCalendarRepository;

    @Autowired
    public SlaPolicyService(
            SlaPolicyRepository slaPolicyRepository,
            ManagedServiceRepository managedServiceRepository,
            TenantRepository tenantRepository,
            SlaPolicyMapper slaPolicyMapper,
            BusinessCalendarRepository businessCalendarRepository
    ) {
        this.slaPolicyRepository = slaPolicyRepository;
        this.managedServiceRepository = managedServiceRepository;
        this.tenantRepository = tenantRepository;
        this.slaPolicyMapper = slaPolicyMapper;
        this.businessCalendarRepository = businessCalendarRepository;
    }

    public SlaPolicyService(SlaPolicyRepository policies,ManagedServiceRepository services,TenantRepository tenants,SlaPolicyMapper mapper){this(policies,services,tenants,mapper,null);}

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Transactional
    public SlaPolicyResponse create(SlaPolicyRequest request, UUID tenantId) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(TenantNotFoundException::new);
        ManagedService managedService = managedServiceRepository.findByIdAndTenantId(
                request.managedServiceId(),
                tenantId
        ).orElseThrow(ManagedServiceNotFoundException::new);

        if (slaPolicyRepository.existsByTenantIdAndManagedServiceIdAndPriority(
                tenantId,
                request.managedServiceId(),
                request.priority()
        )) {
            throw new SlaPolicyAlreadyExistsException();
        }

        SlaPolicy slaPolicy = new SlaPolicy(
                tenant,
                managedService,
                request.name(),
                request.priority(),
                request.firstResponseMinutes(),
                request.resolutionMinutes()
        );

        return slaPolicyMapper.toResponse(slaPolicyRepository.save(slaPolicy));
    }

    public List<SlaPolicyResponse> findAllByTenant(UUID tenantId) {
        tenantRepository.findById(tenantId)
                .orElseThrow(TenantNotFoundException::new);

        return slaPolicyMapper.toResponseList(
                slaPolicyRepository.findAllByTenantId(tenantId)
        );
    }

    public SlaPolicyResponse findById(UUID slaPolicyId, UUID tenantId) {
        SlaPolicy slaPolicy = findByIdAndTenant(slaPolicyId, tenantId);

        return slaPolicyMapper.toResponse(slaPolicy);
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Transactional
    public SlaPolicyResponse update(
            UUID slaPolicyId,
            UUID tenantId,
            SlaPolicyRequest request
    ) {
        SlaPolicy slaPolicy = findByIdAndTenant(slaPolicyId, tenantId);

        if (!slaPolicy.getManagedServiceId().equals(request.managedServiceId())) {
            throw new InvalidSlaPolicyException(
                    "Managed service cannot be changed for an existing SLA policy"
            );
        }

        if (slaPolicyRepository.existsByTenantIdAndManagedServiceIdAndPriorityAndIdNot(
                tenantId,
                request.managedServiceId(),
                request.priority(),
                slaPolicyId
        )) {
            throw new SlaPolicyAlreadyExistsException();
        }

        slaPolicy.update(
                request.name(),
                request.priority(),
                request.firstResponseMinutes(),
                request.resolutionMinutes()
        );

        return slaPolicyMapper.toResponse(slaPolicy);
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public void delete(UUID slaPolicyId, UUID tenantId) {
        SlaPolicy slaPolicy = findByIdAndTenant(slaPolicyId, tenantId);

        slaPolicyRepository.delete(slaPolicy);
    }

    private SlaPolicy findByIdAndTenant(UUID slaPolicyId, UUID tenantId) {
        return slaPolicyRepository.findByIdAndTenantId(slaPolicyId, tenantId)
                .orElseThrow(SlaPolicyNotFoundException::new);
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Transactional
    public UUID associateCalendar(UUID slaPolicyId, UUID tenantId, UUID calendarId) {
        SlaPolicy policy = findByIdAndTenant(slaPolicyId, tenantId);
        policy.useCalendar(calendarId == null ? null : businessCalendarRepository.findByIdAndTenantId(calendarId, tenantId)
                .orElseThrow(() -> new java.util.NoSuchElementException("Business calendar not found")));
        return policy.getCalendarId();
    }

    @Transactional(readOnly = true)
    public UUID findCalendar(UUID slaPolicyId, UUID tenantId) { return findByIdAndTenant(slaPolicyId, tenantId).getCalendarId(); }
}
