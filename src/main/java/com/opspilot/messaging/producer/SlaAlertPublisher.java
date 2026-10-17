package com.opspilot.messaging.producer;

import com.opspilot.messaging.config.RabbitConfig;
import com.opspilot.messaging.event.SlaAlertEvent;
import com.opspilot.model.TicketSlaAlert;
import com.opspilot.repository.TicketSlaAlertRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.AmqpTimeoutException;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Slf4j
@Component
@RequiredArgsConstructor
public class SlaAlertPublisher {

    private final RabbitTemplate rabbitTemplate;
    private final TicketSlaAlertRepository repository;

    @Value("${app.sla.publisher-confirm-timeout:5s}")
    private Duration publisherConfirmTimeout;

    @Scheduled(
            fixedDelayString = "${app.sla.publish-interval-ms:30000}"
    )
    @Transactional
    public void publishPendingAlerts() {

        Instant now = Instant.now();

        List<TicketSlaAlert> alerts =
                repository.lockPendingForPublication(
                        now.minus(Duration.ofMinutes(3)),
                        100
                );

        for (TicketSlaAlert alert : alerts) {

            SlaAlertEvent event =
                    new SlaAlertEvent(alert.getId());

            publishConfirmed(alert, event);

            alert.markPublished(now);

            log.info(
                    "SLA alert published. alertId={}",
                    alert.getId()
            );
        }
    }

    private void publishConfirmed(TicketSlaAlert alert, SlaAlertEvent event) {
        CorrelationData correlation = new CorrelationData(alert.getId().toString());
        rabbitTemplate.convertAndSend(
                RabbitConfig.OPSPILOT_EXCHANGE,
                RabbitConfig.SLA_ALERT_ROUTING_KEY,
                event,
                message -> {
                    message.getMessageProperties().setDeliveryMode(
                            MessageDeliveryMode.PERSISTENT);
                    message.getMessageProperties().setMessageId(
                            alert.getId().toString());
                    message.getMessageProperties().setCorrelationId(
                            alert.getId().toString());
                    return message;
                },
                correlation
        );

        try {
            CorrelationData.Confirm confirm = correlation.getFuture().get(
                    publisherConfirmTimeout.toMillis(), TimeUnit.MILLISECONDS);
            if (!confirm.ack()) {
                throw new AmqpException("Broker rejected SLA alert "
                        + alert.getId() + ": " + confirm.reason());
            }
            if (correlation.getReturned() != null) {
                throw new AmqpException("SLA alert was not routed: "
                        + alert.getId());
            }
        } catch (TimeoutException exception) {
            throw new AmqpTimeoutException(
                    "Timed out waiting for SLA alert publisher confirm", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AmqpException("Interrupted waiting for publisher confirm", exception);
        } catch (ExecutionException exception) {
            throw new AmqpException("Failed to confirm SLA alert publication",
                    exception.getCause());
        }
    }
}
