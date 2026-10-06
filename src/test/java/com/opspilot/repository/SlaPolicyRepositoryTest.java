package com.opspilot.repository;

import com.opspilot.enums.TicketPriority;
import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.model.ManagedService;
import com.opspilot.model.SlaPolicy;
import com.opspilot.model.Tenant;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@Testcontainers
class SlaPolicyRepositoryTest extends PostgresIntegrationTest {

    @Autowired
    private SlaPolicyRepository slaPolicyRepository;
    @Autowired
    private ManagedServiceRepository managedServiceRepository;
    @Autowired
    private TenantRepository tenantRepository;
    @Autowired
    private EntityManager entityManager;

    @Test
    void shouldScopeDerivedQueriesByTenant() {
        Tenant tenantA = tenantRepository.saveAndFlush(new Tenant("Tenant A", "sla-repository-a"));
        Tenant tenantB = tenantRepository.saveAndFlush(new Tenant("Tenant B", "sla-repository-b"));
        ManagedService serviceA = managedServiceRepository.saveAndFlush(
                new ManagedService(tenantA, "Service A", null)
        );
        ManagedService serviceB = managedServiceRepository.saveAndFlush(
                new ManagedService(tenantB, "Service B", null)
        );
        SlaPolicy policyA = slaPolicyRepository.saveAndFlush(
                new SlaPolicy(tenantA, serviceA, "High A", TicketPriority.HIGH, 30, 480)
        );
        SlaPolicy policyB = slaPolicyRepository.saveAndFlush(
                new SlaPolicy(tenantB, serviceB, "High B", TicketPriority.HIGH, 60, 720)
        );
        entityManager.clear();

        List<SlaPolicy> tenantAPolicies = slaPolicyRepository.findAllByTenantId(tenantA.getId());

        assertEquals(1, tenantAPolicies.size());
        assertEquals(policyA.getId(), tenantAPolicies.getFirst().getId());
        assertTrue(slaPolicyRepository.findByIdAndTenantId(
                policyA.getId(), tenantA.getId()
        ).isPresent());
        assertFalse(slaPolicyRepository.findByIdAndTenantId(
                policyA.getId(), tenantB.getId()
        ).isPresent());
        assertEquals(
                policyB.getId(),
                slaPolicyRepository.findAllByTenantId(tenantB.getId()).getFirst().getId()
        );
    }

    @Test
    void shouldPersistSlaPolicyUpdates() {
        Tenant tenant = tenantRepository.saveAndFlush(new Tenant("Tenant", "sla-persistence"));
        ManagedService managedService = managedServiceRepository.saveAndFlush(
                new ManagedService(tenant, "Payments", null)
        );
        SlaPolicy policy = slaPolicyRepository.saveAndFlush(
                new SlaPolicy(tenant, managedService, "Low", TicketPriority.LOW, 120, 1440)
        );

        policy.update("Critical", TicketPriority.CRITICAL, 15, 240);
        slaPolicyRepository.saveAndFlush(policy);
        entityManager.clear();

        SlaPolicy reloaded = slaPolicyRepository.findById(policy.getId()).orElseThrow();
        assertEquals("Critical", reloaded.getName());
        assertEquals(managedService.getId(), reloaded.getManagedService().getId());
        assertEquals(TicketPriority.CRITICAL, reloaded.getPriority());
        assertEquals(15, reloaded.getFirstResponseMinutes());
        assertEquals(240, reloaded.getResolutionMinutes());
        assertTrue(reloaded.isActive());
        assertNotNull(reloaded.getUpdatedAt());
    }

    @Test
    void shouldAllowOnlyOnePolicyPerServiceAndPriority() {
        Tenant tenant = tenantRepository.saveAndFlush(new Tenant("Tenant", "sla-unique-policy"));
        ManagedService payments = managedServiceRepository.saveAndFlush(
                new ManagedService(tenant, "Payments", null)
        );
        ManagedService orders = managedServiceRepository.saveAndFlush(
                new ManagedService(tenant, "Orders", null)
        );
        SlaPolicy highPayments = slaPolicyRepository.saveAndFlush(
                new SlaPolicy(tenant, payments, "High Payments", TicketPriority.HIGH, 30, 240)
        );
        slaPolicyRepository.saveAndFlush(
                new SlaPolicy(tenant, payments, "Low Payments", TicketPriority.LOW, 120, 1440)
        );
        slaPolicyRepository.saveAndFlush(
                new SlaPolicy(tenant, orders, "High Orders", TicketPriority.HIGH, 60, 480)
        );

        assertTrue(slaPolicyRepository.existsByTenantIdAndManagedServiceIdAndPriority(
                tenant.getId(), payments.getId(), TicketPriority.HIGH
        ));
        assertFalse(slaPolicyRepository.existsByTenantIdAndManagedServiceIdAndPriorityAndIdNot(
                tenant.getId(), payments.getId(), TicketPriority.HIGH, highPayments.getId()
        ));
        assertThrows(DataIntegrityViolationException.class, () -> slaPolicyRepository.saveAndFlush(
                new SlaPolicy(
                        tenant,
                        payments,
                        "Duplicate High Payments",
                        TicketPriority.HIGH,
                        15,
                        120
                )
        ));
    }

    @Test
    void shouldFindOnlyActivePolicyForTenantServiceAndPriority() {
        Tenant tenant = tenantRepository.saveAndFlush(new Tenant("Tenant", "sla-active-lookup"));
        ManagedService managedService = managedServiceRepository.saveAndFlush(
                new ManagedService(tenant, "Payments", null)
        );
        SlaPolicy policy = slaPolicyRepository.saveAndFlush(
                new SlaPolicy(tenant, managedService, "High", TicketPriority.HIGH, 30, 240)
        );

        assertEquals(
                policy.getId(),
                slaPolicyRepository
                        .findByTenantIdAndManagedServiceIdAndPriorityAndActiveTrue(
                                tenant.getId(), managedService.getId(), TicketPriority.HIGH
                        )
                        .orElseThrow()
                        .getId()
        );

        policy.deactivate();
        slaPolicyRepository.saveAndFlush(policy);

        assertTrue(slaPolicyRepository
                .findByTenantIdAndManagedServiceIdAndPriorityAndActiveTrue(
                        tenant.getId(), managedService.getId(), TicketPriority.HIGH
                )
                .isEmpty());
    }
}
