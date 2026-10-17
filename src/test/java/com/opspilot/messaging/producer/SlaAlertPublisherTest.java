package com.opspilot.messaging.producer;

import com.opspilot.messaging.config.RabbitConfig;
import com.opspilot.model.TicketSlaAlert;
import com.opspilot.repository.TicketSlaAlertRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SlaAlertPublisherTest {

    private final RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
    private final TicketSlaAlertRepository repository =
            mock(TicketSlaAlertRepository.class);
    private final SlaAlertPublisher publisher =
            new SlaAlertPublisher(rabbitTemplate, repository);
    private TicketSlaAlert alert;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(publisher, "publisherConfirmTimeout",
                Duration.ofSeconds(1));
        alert = mock(TicketSlaAlert.class);
        when(alert.getId()).thenReturn(UUID.randomUUID());
        when(repository.lockPendingForPublication(any(Instant.class), eq(100)))
                .thenReturn(List.of(alert));
    }

    @Test
    void publishesPersistentTraceableEventAndMarksAfterBrokerAck() {
        acknowledgePublish(true);

        publisher.publishPendingAlerts();

        ArgumentCaptor<MessagePostProcessor> postProcessor =
                ArgumentCaptor.forClass(MessagePostProcessor.class);
        verify(rabbitTemplate).convertAndSend(
                eq(RabbitConfig.OPSPILOT_EXCHANGE),
                eq(RabbitConfig.SLA_ALERT_ROUTING_KEY),
                any(), postProcessor.capture(), any(CorrelationData.class));
        verify(alert).markPublished(any(Instant.class));
    }

    @Test
    void brokerNackRollsBackPublicationMarker() {
        acknowledgePublish(false);

        assertThrows(AmqpException.class, publisher::publishPendingAlerts);

        verify(alert, never()).markPublished(any());
    }

    private void acknowledgePublish(boolean ack) {
        doAnswer(invocation -> {
            CorrelationData data = invocation.getArgument(4);
            data.getFuture().complete(new CorrelationData.Confirm(
                    ack, ack ? null : "broker nack"));
            return null;
        }).when(rabbitTemplate).convertAndSend(
                anyString(), anyString(), any(),
                any(MessagePostProcessor.class), any(CorrelationData.class));
    }
}
