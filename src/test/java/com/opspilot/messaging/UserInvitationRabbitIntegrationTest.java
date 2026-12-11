package com.opspilot.messaging;

import com.opspilot.integration.RabbitTestContainer;
import com.opspilot.mail.EmailService;
import com.opspilot.messaging.config.RabbitConfig;
import com.opspilot.messaging.consumer.UserInvitationConsumer;
import com.opspilot.messaging.event.UserInvitationEvent;
import com.opspilot.messaging.recovery.SlaAlertDeadLetterRecoverer;
import com.opspilot.messaging.recovery.TicketAiDeadLetterRecoverer;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.annotation.EnableRabbit;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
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

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@SpringBootTest(classes = UserInvitationRabbitIntegrationTest.RabbitTestApplication.class)
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class UserInvitationRabbitIntegrationTest {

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
        registry.add("app.invitation.retry.max-attempts", () -> 3);
        registry.add("app.invitation.retry.initial-interval", () -> "10ms");
        registry.add("app.invitation.retry.max-interval", () -> "20ms");
    }

    @SpringBootConfiguration
    @ImportAutoConfiguration(RabbitAutoConfiguration.class)
    @EnableRabbit
    @Import({RabbitConfig.class, UserInvitationConsumer.class})
    static class RabbitTestApplication {
        @Bean
        EmailService emailService() {
            return mock(EmailService.class);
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
    @Autowired EmailService emailService;

    @Test
    void retriesTransientFailuresAndRoutesExhaustedOrPermanentOnesToDlq() {
        UserInvitationEvent success = event();
        send(success);
        verify(emailService, timeout(10_000)).sendInvitation(
                success.email(), success.name(), success.invitationToken());

        UserInvitationEvent recovered = event();
        doThrow(new MailSendException("smtp down")).doNothing()
                .when(emailService).sendInvitation(
                        recovered.email(), recovered.name(), recovered.invitationToken());
        send(recovered);
        verify(emailService, timeout(10_000).times(2)).sendInvitation(
                recovered.email(), recovered.name(), recovered.invitationToken());

        UserInvitationEvent permanent = event();
        doThrow(new MailAuthenticationException("invalid credentials"))
                .when(emailService).sendInvitation(
                        permanent.email(), permanent.name(), permanent.invitationToken());
        send(permanent);
        assertEquals(permanent, receiveDeadLetterEvent());
        verify(emailService, times(1)).sendInvitation(
                permanent.email(), permanent.name(), permanent.invitationToken());

        UserInvitationEvent exhausted = event();
        doThrow(new MailSendException("smtp down"))
                .when(emailService).sendInvitation(
                        exhausted.email(), exhausted.name(), exhausted.invitationToken());
        send(exhausted);
        assertEquals(exhausted, receiveDeadLetterEvent());
        verify(emailService, times(3)).sendInvitation(
                exhausted.email(), exhausted.name(), exhausted.invitationToken());

        assertNull(rabbitTemplate.receive(RabbitConfig.USER_INVITATION_QUEUE, 100));
        assertNull(rabbitTemplate.receive(RabbitConfig.USER_INVITATION_DLQ, 100));
    }

    @Test
    void routesUnreadablePayloadToDlqInsteadOfDroppingIt() {
        byte[] body = "{not-json".getBytes(StandardCharsets.UTF_8);
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        rabbitTemplate.send(RabbitConfig.OPSPILOT_EXCHANGE,
                RabbitConfig.USER_INVITED_ROUTING_KEY, new Message(body, properties));

        Message deadLetter = rabbitTemplate.receive(RabbitConfig.USER_INVITATION_DLQ, 10_000);

        assertNotNull(deadLetter, "an unreadable invitation must be kept in the DLQ");
        assertArrayEquals(body, deadLetter.getBody());
        verify(emailService, times(0)).sendInvitation(anyString(), anyString(), anyString());
    }

    private UserInvitationEvent event() {
        String id = UUID.randomUUID().toString();
        return new UserInvitationEvent(UUID.randomUUID(), "Invited " + id,
                id + "@opspilot.test", "token-" + id);
    }

    private void send(UserInvitationEvent event) {
        rabbitTemplate.convertAndSend(RabbitConfig.OPSPILOT_EXCHANGE,
                RabbitConfig.USER_INVITED_ROUTING_KEY, event);
    }

    private UserInvitationEvent receiveDeadLetterEvent() {
        Message message = rabbitTemplate.receive(RabbitConfig.USER_INVITATION_DLQ, 10_000);
        assertNotNull(message);
        return (UserInvitationEvent) rabbitTemplate.getMessageConverter().fromMessage(message);
    }
}
