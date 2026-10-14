package com.opspilot.messaging.config;

import com.opspilot.messaging.event.TicketResolvedEvent;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.retry.RepublishMessageRecovererWithConfirms;
import org.springframework.amqp.rabbit.core.AmqpNackReceivedException;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TicketEmbeddingDlqRecovererTest {

    @Test
    void republishesPersistentOriginalEventWithTenantAndTicketIds() {
        RabbitTemplate template = mock(RabbitTemplate.class);
        RepublishMessageRecovererWithConfirms recoverer =
                new RepublishMessageRecovererWithConfirms(
                        template, RabbitConfig.TICKET_EMBEDDING_DLX,
                        RabbitConfig.TICKET_EMBEDDING_FAILED_ROUTING_KEY,
                        org.springframework.amqp.rabbit.connection.CachingConnectionFactory.ConfirmType.CORRELATED);
        recoverer.includeStackTrace(false);
        TicketResolvedEvent event = new TicketResolvedEvent(UUID.randomUUID(), UUID.randomUUID());
        RabbitConfig config = new RabbitConfig();
        Message original = config.messageConverter().toMessage(event, new MessageProperties());

        doAnswer(invocation -> {
            Message republished = invocation.getArgument(2);
            CorrelationData correlation = invocation.getArgument(3);
            assertArrayEquals(original.getBody(), republished.getBody());
            assertEquals(event, config.messageConverter().fromMessage(republished));
            assertEquals(org.springframework.amqp.core.MessageDeliveryMode.PERSISTENT,
                    republished.getMessageProperties().getDeliveryMode());
            correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(template).send(eq(RabbitConfig.TICKET_EMBEDDING_DLX),
                eq(RabbitConfig.TICKET_EMBEDDING_FAILED_ROUTING_KEY),
                any(Message.class), any(CorrelationData.class));

        recoverer.recover(original, new RuntimeException("Ollama unavailable"));

        verify(template).send(eq(RabbitConfig.TICKET_EMBEDDING_DLX),
                eq(RabbitConfig.TICKET_EMBEDDING_FAILED_ROUTING_KEY),
                same(original), any(CorrelationData.class));
    }

    @Test
    void brokerNackKeepsRecoveryFromSucceeding() {
        RabbitTemplate template = mock(RabbitTemplate.class);
        RepublishMessageRecovererWithConfirms recoverer =
                new RepublishMessageRecovererWithConfirms(
                        template, RabbitConfig.TICKET_EMBEDDING_DLX,
                        RabbitConfig.TICKET_EMBEDDING_FAILED_ROUTING_KEY,
                        org.springframework.amqp.rabbit.connection.CachingConnectionFactory.ConfirmType.CORRELATED);
        Message original = new RabbitConfig().messageConverter().toMessage(
                new TicketResolvedEvent(UUID.randomUUID(), UUID.randomUUID()),
                new MessageProperties());
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(false, "broker nack"));
            return null;
        }).when(template).send(eq(RabbitConfig.TICKET_EMBEDDING_DLX),
                eq(RabbitConfig.TICKET_EMBEDDING_FAILED_ROUTING_KEY),
                any(Message.class), any(CorrelationData.class));

        assertThrows(AmqpNackReceivedException.class,
                () -> recoverer.recover(original, new RuntimeException("failed")));
    }
}
