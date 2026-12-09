package com.opspilot.messaging.producer;

import com.opspilot.messaging.config.OutboxDestination;
import com.opspilot.model.OutboxEvent;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.AmqpTimeoutException;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static com.opspilot.messaging.config.RabbitConfig.OPSPILOT_EXCHANGE;
import static com.opspilot.messaging.config.RabbitConfig.TICKET_CORRELATION_ROUTING_KEY;
import static com.opspilot.messaging.config.RabbitConfig.TICKET_CREATED_ROUTING_KEY;
import static com.opspilot.messaging.config.RabbitConfig.TICKET_RESOLVED_ROUTING_KEY;
import static com.opspilot.messaging.config.RabbitConfig.USER_INVITED_ROUTING_KEY;

/**
 * Publishes outbox events to RabbitMQ and waits for the broker confirmation.
 * The outbox id goes in {@code messageId}, so consumers can detect redeliveries.
 */
@Component
public class RabbitOutboxEventPublisher implements OutboxEventPublisher {

    private final RabbitTemplate rabbitTemplate;

    @Value("${app.outbox.publisher-confirm-timeout:5s}")
    private Duration publisherConfirmTimeout;

    public RabbitOutboxEventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    @Override
    public OutboxDestination destination() {
        return OutboxDestination.RABBITMQ;
    }

    @Override
    public void publish(OutboxEvent event) {
        UUID outboxEventId = event.getId();
        CorrelationData correlation = new CorrelationData(outboxEventId.toString());
        rabbitTemplate.convertAndSend(
                OPSPILOT_EXCHANGE,
                routingKey(event.getEventType()),
                event.toMessage(),
                message -> {
                    message.getMessageProperties().setDeliveryMode(
                            MessageDeliveryMode.PERSISTENT
                    );
                    message.getMessageProperties().setMessageId(
                            outboxEventId.toString()
                    );
                    message.getMessageProperties().setCorrelationId(
                            outboxEventId.toString()
                    );
                    return message;
                },
                correlation
        );

        waitForConfirmation(outboxEventId, correlation);
    }

    private String routingKey(String eventType) {
        return switch (eventType) {
            case OutboxEvent.TICKET_CREATED -> TICKET_CREATED_ROUTING_KEY;
            case OutboxEvent.TICKET_RESOLVED -> TICKET_RESOLVED_ROUTING_KEY;
            case OutboxEvent.TICKET_CORRELATION_REQUESTED -> TICKET_CORRELATION_ROUTING_KEY;
            case OutboxEvent.USER_INVITED -> USER_INVITED_ROUTING_KEY;
            default -> throw new IllegalStateException(
                    "No RabbitMQ routing key for outbox event type: " + eventType);
        };
    }

    private void waitForConfirmation(
            UUID outboxEventId,
            CorrelationData correlation
    ) {
        try {
            CorrelationData.Confirm confirm = correlation.getFuture().get(
                    publisherConfirmTimeout.toMillis(),
                    TimeUnit.MILLISECONDS
            );
            if (!confirm.ack()) {
                throw new AmqpException("Broker rejected outbox event "
                        + outboxEventId + ": " + confirm.reason());
            }
            if (correlation.getReturned() != null) {
                throw new AmqpException("Outbox event was not routed: "
                        + outboxEventId);
            }
        } catch (TimeoutException exception) {
            throw new AmqpTimeoutException(
                    "Timed out waiting for outbox publisher confirm",
                    exception
            );
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AmqpException(
                    "Interrupted waiting for outbox publisher confirm",
                    exception
            );
        } catch (ExecutionException exception) {
            throw new AmqpException(
                    "Failed to confirm outbox event publication",
                    exception.getCause()
            );
        }
    }
}
