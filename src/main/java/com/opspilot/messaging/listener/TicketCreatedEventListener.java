package com.opspilot.messaging.listener;

import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.messaging.producer.TicketCreatedProducer;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class TicketCreatedEventListener {

    private final TicketCreatedProducer ticketCreatedProducer;

    public TicketCreatedEventListener(
            TicketCreatedProducer ticketCreatedProducer
    ) {
        this.ticketCreatedProducer = ticketCreatedProducer;
    }

    @TransactionalEventListener(
            phase = TransactionPhase.AFTER_COMMIT
    )
    public void handle(TicketCreatedEvent event) {
        ticketCreatedProducer.publish(
                event.ticketId(),
                event.tenantId()
        );
    }
}
