package com.opspilot.messaging.listener;

import com.opspilot.messaging.event.TicketCorrelationRequestedEvent;
import com.opspilot.messaging.producer.TicketCorrelationProducer;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.transaction.event.TransactionalEventListenerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class TicketCorrelationEventListenerTest {

    private final TicketCorrelationProducer producer = mock(TicketCorrelationProducer.class);
    private final TicketCorrelationRequestedEvent event =
            new TicketCorrelationRequestedEvent(UUID.randomUUID(), UUID.randomUUID());

    @Test
    void publishesOnlyAfterCommit() {
        try (AnnotationConfigApplicationContext context = context()) {
            inTransaction(() -> {
                context.publishEvent(event);

                verifyNoInteractions(producer);
                completeTransaction(TransactionSynchronization.STATUS_COMMITTED);
                verify(producer).publish(event);
            });
        }
    }

    @Test
    void doesNotPublishAfterRollback() {
        try (AnnotationConfigApplicationContext context = context()) {
            inTransaction(() -> {
                context.publishEvent(event);

                completeTransaction(TransactionSynchronization.STATUS_ROLLED_BACK);
                verifyNoInteractions(producer);
            });
        }
    }

    private void inTransaction(Runnable body) {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            body.run();
        } finally {
            TransactionSynchronizationManager.clear();
        }
    }

    private void completeTransaction(int status) {
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(synchronization -> synchronization.afterCompletion(status));
    }

    private AnnotationConfigApplicationContext context() {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.registerBean(TicketCorrelationProducer.class, () -> producer);
        context.registerBean(TransactionalEventListenerFactory.class);
        context.registerBean(TicketCorrelationEventListener.class);
        context.refresh();
        return context;
    }
}
