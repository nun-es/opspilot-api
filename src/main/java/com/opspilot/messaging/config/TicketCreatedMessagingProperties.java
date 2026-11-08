package com.opspilot.messaging.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "opspilot.messaging.ticket-created")
public record TicketCreatedMessagingProperties(
        @DefaultValue("RABBITMQ") OutboxDestination provider
) {
}
