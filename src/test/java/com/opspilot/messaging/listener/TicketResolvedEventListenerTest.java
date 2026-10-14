package com.opspilot.messaging.listener;

import com.opspilot.messaging.event.TicketResolvedEvent;
import com.opspilot.messaging.producer.TicketResolvedProducer;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.UUID;

import static org.mockito.Mockito.*;

class TicketResolvedEventListenerTest {
    @Test void publishesOnlyAfterCommit() {
        TicketResolvedProducer producer = mock(TicketResolvedProducer.class);
        try (AnnotationConfigApplicationContext context = context(producer)) {
            TicketResolvedEvent event = new TicketResolvedEvent(UUID.randomUUID(), UUID.randomUUID());
            TransactionSynchronizationManager.initSynchronization();
            TransactionSynchronizationManager.setActualTransactionActive(true);
            try {
                context.publishEvent(event);
                verifyNoInteractions(producer);
                TransactionSynchronizationManager.getSynchronizations()
                        .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_COMMITTED));
                verify(producer).publish(event);
            } finally {
                TransactionSynchronizationManager.clear();
            }
        }
    }

    @Test void doesNotPublishAfterRollback() {
        TicketResolvedProducer producer = mock(TicketResolvedProducer.class);
        try (AnnotationConfigApplicationContext context = context(producer)) {
            TransactionSynchronizationManager.initSynchronization();
            TransactionSynchronizationManager.setActualTransactionActive(true);
            try {
                context.publishEvent(new TicketResolvedEvent(UUID.randomUUID(), UUID.randomUUID()));
                TransactionSynchronizationManager.getSynchronizations().forEach(
                        sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
                verifyNoInteractions(producer);
            } finally {
                TransactionSynchronizationManager.clear();
            }
        }
    }

    private AnnotationConfigApplicationContext context(TicketResolvedProducer producer) {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.registerBean(TicketResolvedProducer.class, () -> producer);
        context.registerBean(org.springframework.transaction.event.TransactionalEventListenerFactory.class);
        context.registerBean(TicketResolvedEventListener.class);
        context.refresh();
        return context;
    }
}
