package com.opspilot.messaging.producer;

import com.opspilot.messaging.config.OutboxDestination;
import com.opspilot.messaging.event.TicketCreatedEvent;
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
import static com.opspilot.messaging.config.RabbitConfig.TICKET_CREATED_ROUTING_KEY;

@Component
public class TicketCreatedProducer implements TicketCreatedPublisher {

    private final RabbitTemplate rabbitTemplate;

    @Value("${app.outbox.publisher-confirm-timeout:5s}")
    private Duration publisherConfirmTimeout;

    public TicketCreatedProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    @Override
    public OutboxDestination destination() {
        return OutboxDestination.RABBITMQ;
    }

    @Override
    public void publish(UUID outboxEventId, TicketCreatedEvent event) {
        CorrelationData correlation = new CorrelationData(outboxEventId.toString());
        rabbitTemplate.convertAndSend(
                OPSPILOT_EXCHANGE,
                TICKET_CREATED_ROUTING_KEY,
                event,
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
