package com.opspilot.messaging.producer;

import com.opspilot.messaging.config.OutboxDestination;
import com.opspilot.model.OutboxEvent;

/**
 * Delivers a stored outbox event to one transport. It must return only after
 * the transport accepted the message, and throw otherwise so the event is
 * retried.
 */
public interface OutboxEventPublisher {

    OutboxDestination destination();

    void publish(OutboxEvent event);
}
