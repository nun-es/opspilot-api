package com.opspilot.messaging.listener;

import com.opspilot.messaging.config.TicketCreatedMessagingProperties;
import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.model.OutboxEvent;
import com.opspilot.repository.OutboxEventRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class TicketCreatedEventListener {

    private final OutboxEventRepository outboxEventRepository;
    private final TicketCreatedMessagingProperties messagingProperties;

    public TicketCreatedEventListener(
            OutboxEventRepository outboxEventRepository,
            TicketCreatedMessagingProperties messagingProperties
    ) {
        this.outboxEventRepository = outboxEventRepository;
        this.messagingProperties = messagingProperties;
    }

    @TransactionalEventListener(
            phase = TransactionPhase.BEFORE_COMMIT
    )
    public void handle(TicketCreatedEvent event) {
        outboxEventRepository.save(OutboxEvent.ticketCreated(
                event,
                messagingProperties.provider()
        ));
    }
}
