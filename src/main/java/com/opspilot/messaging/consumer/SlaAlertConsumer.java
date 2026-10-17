package com.opspilot.messaging.consumer;

import com.opspilot.messaging.config.RabbitConfig;
import com.opspilot.messaging.event.SlaAlertEvent;
import com.opspilot.service.SlaAlertProcessingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class SlaAlertConsumer {

    private final SlaAlertProcessingService processingService;

    @RabbitListener(
            queues = RabbitConfig.SLA_ALERT_QUEUE,
            containerFactory = "slaAlertListenerContainerFactory"
    )
    public void consume(SlaAlertEvent event) {

        if (event == null || event.alertId() == null) {
            throw new IllegalArgumentException("SLA alert event must contain an alertId");
        }

        log.info(
                "Processing SLA alert. alertId={}",
                event.alertId()
        );

        processingService.process(event.alertId());
    }
}
