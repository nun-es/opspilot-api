package com.opspilot.messaging;

import com.opspilot.integration.RabbitTestContainer;
import com.opspilot.messaging.config.RabbitConfig;
import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.messaging.recovery.SlaAlertDeadLetterRecoverer;
import com.opspilot.messaging.recovery.TicketAiDeadLetterRecoverer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.amqp.autoconfigure.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

/**
 * Exercises the real {@code ticketAiDlqRepublishRecoverer} bean against a broker:
 * a DLQ publication the broker does not confirm must fail loudly, so the source
 * message is requeued instead of being acknowledged and lost.
 */
@SpringBootTest(classes = TicketAiDlqRabbitIntegrationTest.RabbitTestApplication.class)
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class TicketAiDlqRabbitIntegrationTest {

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
    }

    @SpringBootConfiguration
    @ImportAutoConfiguration(RabbitAutoConfiguration.class)
    @Import(RabbitConfig.class)
    static class RabbitTestApplication {
        @Bean
        TicketAiDeadLetterRecoverer ticketAiDeadLetterRecoverer() {
            return mock(TicketAiDeadLetterRecoverer.class);
        }

        @Bean
        SlaAlertDeadLetterRecoverer slaAlertDeadLetterRecoverer() {
            return mock(SlaAlertDeadLetterRecoverer.class);
        }
    }

    @Autowired
    @Qualifier("ticketAiDlqRepublishRecoverer")
    MessageRecoverer recoverer;

    @Autowired RabbitTemplate rabbitTemplate;
    @Autowired RabbitAdmin rabbitAdmin;
    @Autowired MessageConverter messageConverter;

    @AfterEach
    void restoreTopology() {
        rabbitAdmin.initialize();
    }

    @Test
    void republishesOriginalEventToTheDlq() {
        rabbitAdmin.initialize();
        TicketCreatedEvent event = new TicketCreatedEvent(UUID.randomUUID(), UUID.randomUUID());

        recoverer.recover(toMessage(event), new RuntimeException("Ollama down"));

        Message deadLetter = rabbitTemplate.receive(RabbitConfig.TICKET_AI_ANALYSIS_DLQ, 10_000);
        assertNotNull(deadLetter);
        assertEquals(event, messageConverter.fromMessage(deadLetter));
    }

    @Test
    void failsWhenTheBrokerDoesNotConfirmTheDlqPublication() {
        rabbitAdmin.initialize();
        rabbitAdmin.deleteExchange(RabbitConfig.TICKET_AI_DEAD_LETTER_EXCHANGE);
        Message original = toMessage(
                new TicketCreatedEvent(UUID.randomUUID(), UUID.randomUUID()));

        assertThrows(RuntimeException.class,
                () -> recoverer.recover(original, new RuntimeException("Ollama down")),
                "an unconfirmed DLQ publication must not look successful");
    }

    private Message toMessage(TicketCreatedEvent event) {
        return messageConverter.toMessage(event, new MessageProperties());
    }
}
