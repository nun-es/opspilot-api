package com.opspilot.messaging;

import com.opspilot.integration.RabbitTestContainer;
import com.opspilot.messaging.config.RabbitConfig;
import com.opspilot.messaging.consumer.SlaAlertConsumer;
import com.opspilot.messaging.event.SlaAlertEvent;
import com.opspilot.messaging.recovery.SlaAlertDeadLetterRecoverer;
import com.opspilot.messaging.recovery.TicketAiDeadLetterRecoverer;
import com.opspilot.service.SlaAlertFailureService;
import com.opspilot.service.SlaAlertProcessingService;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.EnableRabbit;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.amqp.autoconfigure.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(classes = SlaAlertRabbitIntegrationTest.RabbitTestApplication.class)
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class SlaAlertRabbitIntegrationTest {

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
        registry.add("app.sla.retry.max-attempts", () -> 3);
        registry.add("app.sla.retry.initial-interval", () -> "10ms");
        registry.add("app.sla.retry.max-interval", () -> "20ms");
    }

    @SpringBootConfiguration
    @ImportAutoConfiguration(RabbitAutoConfiguration.class)
    @EnableRabbit
    @Import({RabbitConfig.class, SlaAlertConsumer.class,
            SlaAlertDeadLetterRecoverer.class})
    static class RabbitTestApplication {
        @Bean SlaAlertProcessingService slaAlertProcessingService() {
            return mock(SlaAlertProcessingService.class);
        }

        @Bean SlaAlertFailureService slaAlertFailureService() {
            return mock(SlaAlertFailureService.class);
        }

        @Bean TicketAiDeadLetterRecoverer ticketAiDeadLetterRecoverer() {
            return mock(TicketAiDeadLetterRecoverer.class);
        }
    }

    @org.springframework.beans.factory.annotation.Autowired RabbitTemplate rabbitTemplate;
    @org.springframework.beans.factory.annotation.Autowired SlaAlertProcessingService processingService;
    @org.springframework.beans.factory.annotation.Autowired SlaAlertFailureService failureService;

    @Test
    void retriesTransientFailuresAndRoutesPermanentOrExhaustedEventsToDlq() {
        SlaAlertEvent success = event();
        send(success);
        verify(processingService, timeout(10_000)).process(success.alertId());

        SlaAlertEvent recovered = event();
        doThrow(new MailSendException("smtp timeout"))
                .doNothing().when(processingService).process(recovered.alertId());
        send(recovered);
        verify(processingService, timeout(10_000).times(2))
                .process(recovered.alertId());

        SlaAlertEvent permanent = event();
        doThrow(new MailAuthenticationException("bad credentials"))
                .when(processingService).process(permanent.alertId());
        send(permanent);
        assertEquals(permanent, receiveDeadLetter());
        verify(processingService).process(permanent.alertId());
        verify(failureService, timeout(10_000)).markFailed(
                eq(permanent.alertId()), any(MailAuthenticationException.class));

        SlaAlertEvent exhausted = event();
        doThrow(new MailSendException("smtp unavailable"))
                .when(processingService).process(exhausted.alertId());
        send(exhausted);
        assertEquals(exhausted, receiveDeadLetter());
        verify(processingService, times(3)).process(exhausted.alertId());
        verify(failureService, timeout(10_000)).markFailed(
                eq(exhausted.alertId()), any(MailSendException.class));

        assertNull(rabbitTemplate.receive(RabbitConfig.SLA_ALERT_QUEUE, 100));
        assertNull(rabbitTemplate.receive(RabbitConfig.SLA_ALERT_DLQ, 100));
    }

    private SlaAlertEvent event() {
        return new SlaAlertEvent(UUID.randomUUID());
    }

    private void send(SlaAlertEvent event) {
        rabbitTemplate.convertAndSend(RabbitConfig.OPSPILOT_EXCHANGE,
                RabbitConfig.SLA_ALERT_ROUTING_KEY, event);
    }

    private SlaAlertEvent receiveDeadLetter() {
        Message message = rabbitTemplate.receive(RabbitConfig.SLA_ALERT_DLQ, 10_000);
        assertNotNull(message);
        return (SlaAlertEvent) rabbitTemplate.getMessageConverter().fromMessage(message);
    }
}
