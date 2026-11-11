package com.opspilot.messaging;

import com.opspilot.integration.RabbitTestContainer;
import com.opspilot.exception.AiProviderPermanentException;
import com.opspilot.exception.AiProviderTransientException;
import com.opspilot.messaging.config.RabbitConfig;
import com.opspilot.messaging.consumer.TicketResolvedConsumer;
import com.opspilot.messaging.event.TicketResolvedEvent;
import com.opspilot.messaging.recovery.TicketAiDeadLetterRecoverer;
import com.opspilot.messaging.recovery.SlaAlertDeadLetterRecoverer;
import com.opspilot.service.TicketSolutionEmbeddingService;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.EnableRabbit;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.amqp.autoconfigure.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.boot.test.context.SpringBootTest;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(classes = TicketEmbeddingRabbitIntegrationTest.RabbitTestApplication.class)
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class TicketEmbeddingRabbitIntegrationTest {

    @Container
    static GenericContainer<?> rabbit = RabbitTestContainer.create();

    @DynamicPropertySource
    static void rabbitProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.rabbitmq.host", rabbit::getHost);
        registry.add("spring.rabbitmq.port", () -> rabbit.getMappedPort(5672));
        registry.add("spring.rabbitmq.username", () -> "guest");
        registry.add("spring.rabbitmq.password", () -> "guest");
        registry.add("spring.rabbitmq.publisher-confirm-type", () -> "correlated");
        registry.add("spring.rabbitmq.publisher-returns", () -> true);
        registry.add("app.embedding.retry.max-attempts", () -> 3);
        registry.add("app.embedding.retry.initial-interval", () -> "10ms");
        registry.add("app.embedding.retry.max-interval", () -> "20ms");
    }

    @SpringBootConfiguration
    @ImportAutoConfiguration(RabbitAutoConfiguration.class)
    @EnableRabbit
    @Import({RabbitConfig.class, TicketResolvedConsumer.class})
    static class RabbitTestApplication {
        @Bean
        TicketSolutionEmbeddingService ticketSolutionEmbeddingService() {
            return mock(TicketSolutionEmbeddingService.class);
        }

        @Bean
        TicketAiDeadLetterRecoverer ticketAiDeadLetterRecoverer() {
            return mock(TicketAiDeadLetterRecoverer.class);
        }

        @Bean
        SlaAlertDeadLetterRecoverer slaAlertDeadLetterRecoverer() {
            return mock(SlaAlertDeadLetterRecoverer.class);
        }
    }

    @Autowired RabbitTemplate rabbitTemplate;
    @Autowired TicketSolutionEmbeddingService service;

    @Test
    void routesFailuresToDedicatedDlqWithoutLosingEventIds() {
        TicketResolvedEvent success = event();
        send(success);
        verify(service, timeout(10_000)).indexTicket(success.tenantId(), success.ticketId());

        TicketResolvedEvent recovered = event();
        doThrow(new AiProviderTransientException("timeout", new RuntimeException()))
                .doNothing().when(service).indexTicket(recovered.tenantId(), recovered.ticketId());
        send(recovered);
        verify(service, timeout(10_000).times(2))
                .indexTicket(recovered.tenantId(), recovered.ticketId());

        TicketResolvedEvent permanent = event();
        doThrow(new AiProviderPermanentException("invalid model"))
                .when(service).indexTicket(permanent.tenantId(), permanent.ticketId());
        send(permanent);
        assertEquals(permanent, receiveDeadLetter());
        verify(service, times(1)).indexTicket(permanent.tenantId(), permanent.ticketId());

        TicketResolvedEvent exhausted = event();
        doThrow(new AiProviderTransientException("Ollama down", new RuntimeException()))
                .when(service).indexTicket(exhausted.tenantId(), exhausted.ticketId());
        send(exhausted);
        assertEquals(exhausted, receiveDeadLetter());
        verify(service, times(3)).indexTicket(exhausted.tenantId(), exhausted.ticketId());

        assertNull(rabbitTemplate.receive(RabbitConfig.TICKET_EMBEDDING_QUEUE, 100));
        assertNull(rabbitTemplate.receive(RabbitConfig.TICKET_EMBEDDING_DLQ, 100));
    }

    private TicketResolvedEvent event() {
        return new TicketResolvedEvent(UUID.randomUUID(), UUID.randomUUID());
    }

    private void send(TicketResolvedEvent event) {
        rabbitTemplate.convertAndSend(RabbitConfig.OPSPILOT_EXCHANGE,
                RabbitConfig.TICKET_RESOLVED_ROUTING_KEY, event);
    }

    private TicketResolvedEvent receiveDeadLetter() {
        Message message = rabbitTemplate.receive(RabbitConfig.TICKET_EMBEDDING_DLQ, 10_000);
        assertNotNull(message);
        return (TicketResolvedEvent) rabbitTemplate.getMessageConverter().fromMessage(message);
    }
}
