package com.opspilot.messaging.producer;

import com.opspilot.messaging.config.OutboxDestination;
import com.opspilot.messaging.event.TicketCorrelationRequestedEvent;
import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.messaging.event.TicketResolvedEvent;
import com.opspilot.messaging.event.UserInvitationEvent;
import com.opspilot.model.OutboxEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.UUID;

import static com.opspilot.messaging.config.RabbitConfig.OPSPILOT_EXCHANGE;
import static com.opspilot.messaging.config.RabbitConfig.TICKET_CORRELATION_ROUTING_KEY;
import static com.opspilot.messaging.config.RabbitConfig.TICKET_CREATED_ROUTING_KEY;
import static com.opspilot.messaging.config.RabbitConfig.TICKET_RESOLVED_ROUTING_KEY;
import static com.opspilot.messaging.config.RabbitConfig.USER_INVITED_ROUTING_KEY;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class RabbitOutboxEventPublisherTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    @InjectMocks
    private RabbitOutboxEventPublisher producer;

    @Test
    void shouldPublishPersistentTraceableEventAfterBrokerAck() {
        ReflectionTestUtils.setField(
                producer,
                "publisherConfirmTimeout",
                Duration.ofSeconds(1)
        );
        UUID ticketId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        OutboxEvent outboxEvent = OutboxEvent.ticketCreated(
                new TicketCreatedEvent(ticketId, tenantId), OutboxDestination.RABBITMQ);
        UUID eventId = outboxEvent.getId();
        acknowledgePublish(true);

        producer.publish(outboxEvent);

        assertEquals(OutboxDestination.RABBITMQ, producer.destination());

        ArgumentCaptor<TicketCreatedEvent> captor = ArgumentCaptor.forClass(
                TicketCreatedEvent.class
        );
        ArgumentCaptor<MessagePostProcessor> postProcessor =
                ArgumentCaptor.forClass(MessagePostProcessor.class);
        verify(rabbitTemplate).convertAndSend(
                eq(OPSPILOT_EXCHANGE),
                eq(TICKET_CREATED_ROUTING_KEY),
                captor.capture(),
                postProcessor.capture(),
                any(CorrelationData.class)
        );
        assertEquals(ticketId, captor.getValue().ticketId());
        assertEquals(tenantId, captor.getValue().tenantId());
        var message = new org.springframework.amqp.core.Message(new byte[0]);
        postProcessor.getValue().postProcessMessage(message);
        assertEquals(eventId.toString(), message.getMessageProperties().getMessageId());
        assertEquals(eventId.toString(), message.getMessageProperties().getCorrelationId());
    }

    @Test
    void shouldPropagateBrokerNack() {
        ReflectionTestUtils.setField(
                producer,
                "publisherConfirmTimeout",
                Duration.ofSeconds(1)
        );
        OutboxEvent outboxEvent = OutboxEvent.ticketCreated(
                new TicketCreatedEvent(UUID.randomUUID(), UUID.randomUUID()), OutboxDestination.RABBITMQ);
        UUID eventId = outboxEvent.getId();
        acknowledgePublish(false);

        AmqpException exception = assertThrows(
                AmqpException.class,
                () -> producer.publish(outboxEvent)
        );

        assertEquals(
                "Broker rejected outbox event " + eventId + ": broker nack",
                exception.getMessage()
        );
    }

    @Test
    void shouldRouteEveryEventTypeToItsQueueBinding() {
        ReflectionTestUtils.setField(producer, "publisherConfirmTimeout", Duration.ofSeconds(1));
        acknowledgePublish(true);
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        TicketResolvedEvent resolved = new TicketResolvedEvent(tenantId, ticketId);
        TicketCorrelationRequestedEvent correlation = new TicketCorrelationRequestedEvent(ticketId, tenantId);
        UserInvitationEvent invitation = new UserInvitationEvent(
                UUID.randomUUID(), "Ana", "ana@opspilot.com", "token");

        producer.publish(OutboxEvent.ticketResolved(resolved));
        producer.publish(OutboxEvent.ticketCorrelationRequested(correlation));
        producer.publish(OutboxEvent.userInvited(tenantId, invitation));

        verify(rabbitTemplate).convertAndSend(eq(OPSPILOT_EXCHANGE), eq(TICKET_RESOLVED_ROUTING_KEY),
                eq(resolved), any(MessagePostProcessor.class), any(CorrelationData.class));
        verify(rabbitTemplate).convertAndSend(eq(OPSPILOT_EXCHANGE), eq(TICKET_CORRELATION_ROUTING_KEY),
                eq(correlation), any(MessagePostProcessor.class), any(CorrelationData.class));
        verify(rabbitTemplate).convertAndSend(eq(OPSPILOT_EXCHANGE), eq(USER_INVITED_ROUTING_KEY),
                eq(invitation), any(MessagePostProcessor.class), any(CorrelationData.class));
    }

    private void acknowledgePublish(boolean ack) {
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(4);
            correlation.getFuture().complete(new CorrelationData.Confirm(
                    ack,
                    ack ? null : "broker nack"
            ));
            return null;
        }).when(rabbitTemplate).convertAndSend(
                any(String.class),
                any(String.class),
                any(Object.class),
                any(MessagePostProcessor.class),
                any(CorrelationData.class)
        );
    }
}
