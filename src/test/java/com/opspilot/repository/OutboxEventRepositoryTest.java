package com.opspilot.repository;

import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.messaging.config.OutboxDestination;
import com.opspilot.messaging.config.TicketCreatedMessagingConfig;
import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.messaging.listener.TicketCreatedEventListener;
import com.opspilot.model.OutboxEvent;
import com.opspilot.model.Tenant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@Testcontainers
@Import({TicketCreatedEventListener.class, TicketCreatedMessagingConfig.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class OutboxEventRepositoryTest extends PostgresIntegrationTest {

    @Autowired
    private OutboxEventRepository outboxEventRepository;
    @Autowired
    private TenantRepository tenantRepository;
    @Autowired
    private ApplicationEventPublisher eventPublisher;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void storesEventWithBusinessTransactionAndDoesNotStoreRolledBackEvent() {
        Tenant tenant = tenantRepository.saveAndFlush(
                new Tenant("Outbox tenant", "outbox-tenant")
        );
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        UUID committedTicketId = UUID.randomUUID();

        transaction.executeWithoutResult(status -> eventPublisher.publishEvent(
                new TicketCreatedEvent(committedTicketId, tenant.getId())
        ));

        OutboxEvent stored = outboxEventRepository.findAll().getFirst();
        assertEquals(committedTicketId, stored.getAggregateId());
        assertEquals(OutboxDestination.RABBITMQ, stored.getDestination());
        assertEquals(
                new TicketCreatedEvent(committedTicketId, tenant.getId()),
                stored.toTicketCreatedEvent()
        );

        transaction.executeWithoutResult(status -> {
            eventPublisher.publishEvent(new TicketCreatedEvent(
                    UUID.randomUUID(),
                    tenant.getId()
            ));
            status.setRollbackOnly();
        });

        assertEquals(1, outboxEventRepository.count());
        assertTrue(outboxEventRepository.findById(stored.getId()).isPresent());
    }
}
