package com.opspilot.messaging.listener;

import com.opspilot.messaging.event.TicketResolvedEvent;
import com.opspilot.messaging.producer.TicketResolvedProducer;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class TicketResolvedEventListener {

    private final TicketResolvedProducer ticketResolvedProducer;

    public TicketResolvedEventListener(
            TicketResolvedProducer ticketResolvedProducer
    ) {
        this.ticketResolvedProducer = ticketResolvedProducer;
    }

    @TransactionalEventListener(
            phase = TransactionPhase.AFTER_COMMIT
    )
    public void handle(TicketResolvedEvent event) {
        ticketResolvedProducer.publish(event);
    }
}