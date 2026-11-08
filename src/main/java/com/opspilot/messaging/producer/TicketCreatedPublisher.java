package com.opspilot.messaging.producer;

import com.opspilot.messaging.config.OutboxDestination;
import com.opspilot.messaging.event.TicketCreatedEvent;

import java.util.UUID;

public interface TicketCreatedPublisher {

    OutboxDestination destination();

    void publish(UUID outboxEventId, TicketCreatedEvent event);
}
