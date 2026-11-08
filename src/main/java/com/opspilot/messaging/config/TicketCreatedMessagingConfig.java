package com.opspilot.messaging.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(TicketCreatedMessagingProperties.class)
public class TicketCreatedMessagingConfig {
}
