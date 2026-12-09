package com.opspilot.messaging.listener;

import com.opspilot.messaging.config.TicketCreatedMessagingProperties;
import com.opspilot.messaging.event.TicketCorrelationRequestedEvent;
import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.messaging.event.TicketResolvedEvent;
import com.opspilot.model.OutboxEvent;
import com.opspilot.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Records domain events in the outbox inside the transaction that produced
 * them, so an event exists if and only if its change was committed. The
 * {@code OutboxPublisher} delivers them to the broker afterwards.
 *
 * <p>{@code fallbackExecution} plus {@code MANDATORY} make an event published
 * outside a transaction fail loudly instead of being silently dropped.
 */
@Component
@RequiredArgsConstructor
public class OutboxEventListener {

    private final OutboxEventRepository outboxEventRepository;
    private final TicketCreatedMessagingProperties messagingProperties;

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.MANDATORY)
    public void handle(TicketCreatedEvent event) {
        outboxEventRepository.save(OutboxEvent.ticketCreated(event, messagingProperties.provider()));
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.MANDATORY)
    public void handle(TicketResolvedEvent event) {
        outboxEventRepository.save(OutboxEvent.ticketResolved(event));
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.MANDATORY)
    public void handle(TicketCorrelationRequestedEvent event) {
        outboxEventRepository.save(OutboxEvent.ticketCorrelationRequested(event));
    }
}
