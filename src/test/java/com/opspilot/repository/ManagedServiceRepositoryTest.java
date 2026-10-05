package com.opspilot.repository;

import com.opspilot.enums.ServiceStatus;
import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.model.ManagedService;
import com.opspilot.model.Tenant;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@Testcontainers
class ManagedServiceRepositoryTest extends PostgresIntegrationTest {

    @Autowired
    private ManagedServiceRepository managedServiceRepository;
    @Autowired
    private TenantRepository tenantRepository;
    @Autowired
    private EntityManager entityManager;

    @Test
    void shouldScopeDerivedQueriesByTenant() {
        Tenant tenantA = tenantRepository.saveAndFlush(new Tenant("Tenant A", "service-tenant-a"));
        Tenant tenantB = tenantRepository.saveAndFlush(new Tenant("Tenant B", "service-tenant-b"));
        ManagedService serviceA = managedServiceRepository.saveAndFlush(
                new ManagedService(tenantA, "Payments", "A")
        );
        ManagedService serviceB = managedServiceRepository.saveAndFlush(
                new ManagedService(tenantB, "Payments", "B")
        );
        entityManager.clear();

        List<ManagedService> tenantAServices = managedServiceRepository.findAllByTenantId(tenantA.getId());

        assertEquals(1, tenantAServices.size());
        assertEquals(serviceA.getId(), tenantAServices.getFirst().getId());
        assertTrue(managedServiceRepository.findByIdAndTenantId(
                serviceA.getId(), tenantA.getId()
        ).isPresent());
        assertTrue(managedServiceRepository.findByIdAndTenantId(
                serviceA.getId(), tenantB.getId()
        ).isEmpty());
        assertTrue(managedServiceRepository.existsByNameAndTenantId("Payments", tenantA.getId()));
        assertEquals(
                serviceB.getId(),
                managedServiceRepository.findAllByTenantId(tenantB.getId()).getFirst().getId()
        );
    }

    @Test
    void shouldAllowSameNameInDifferentTenants() {
        Tenant tenantA = tenantRepository.saveAndFlush(new Tenant("Tenant A", "same-service-name-a"));
        Tenant tenantB = tenantRepository.saveAndFlush(new Tenant("Tenant B", "same-service-name-b"));

        assertDoesNotThrow(() -> {
            managedServiceRepository.saveAndFlush(new ManagedService(tenantA, "Payments", null));
            managedServiceRepository.saveAndFlush(new ManagedService(tenantB, "Payments", null));
        });
    }

    @Test
    void shouldEnforceUniqueNameInsideTenant() {
        Tenant tenant = tenantRepository.saveAndFlush(new Tenant("Tenant", "unique-service-tenant"));
        managedServiceRepository.saveAndFlush(new ManagedService(tenant, "Payments", null));

        assertThrows(DataIntegrityViolationException.class, () -> managedServiceRepository.saveAndFlush(
                new ManagedService(tenant, "Payments", "Duplicate")
        ));
    }

    @Test
    void shouldDetectDuplicateNameOnlyOnAnotherServiceDuringUpdate() {
        Tenant tenant = tenantRepository.saveAndFlush(new Tenant("Tenant", "service-update-tenant"));
        ManagedService payments = managedServiceRepository.saveAndFlush(
                new ManagedService(tenant, "Payments", null)
        );
        ManagedService orders = managedServiceRepository.saveAndFlush(
                new ManagedService(tenant, "Orders", null)
        );

        assertFalse(managedServiceRepository.existsByNameAndTenantIdAndIdNot(
                "Payments", tenant.getId(), payments.getId()
        ));
        assertTrue(managedServiceRepository.existsByNameAndTenantIdAndIdNot(
                "Orders", tenant.getId(), payments.getId()
        ));
        assertFalse(managedServiceRepository.existsByNameAndTenantIdAndIdNot(
                "Orders", UUID.randomUUID(), payments.getId()
        ));
        assertNotEquals(payments.getId(), orders.getId());
    }

    @Test
    void shouldPersistStatusChanges() {
        Tenant tenant = tenantRepository.saveAndFlush(new Tenant("Tenant", "service-status-tenant"));
        ManagedService service = managedServiceRepository.saveAndFlush(
                new ManagedService(tenant, "Payments", null)
        );

        service.updateStatus(ServiceStatus.MAINTENANCE);
        managedServiceRepository.saveAndFlush(service);
        entityManager.clear();

        ManagedService reloaded = managedServiceRepository.findById(service.getId()).orElseThrow();
        assertEquals(ServiceStatus.MAINTENANCE, reloaded.getStatus());
        assertNotNull(reloaded.getUpdatedAt());
    }
}
