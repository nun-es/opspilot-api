package com.opspilot.messaging.listener;

import com.opspilot.messaging.event.TicketCorrelationRequestedEvent;
import com.opspilot.messaging.producer.TicketCorrelationProducer;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class TicketCorrelationEventListener {

    private final TicketCorrelationProducer ticketCorrelationProducer;

    public TicketCorrelationEventListener(TicketCorrelationProducer ticketCorrelationProducer) {
        this.ticketCorrelationProducer = ticketCorrelationProducer;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handle(TicketCorrelationRequestedEvent event) {
        ticketCorrelationProducer.publish(event);
    }
}
