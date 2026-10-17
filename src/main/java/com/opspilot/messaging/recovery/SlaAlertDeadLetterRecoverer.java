package com.opspilot.messaging.recovery;

import com.opspilot.messaging.event.SlaAlertEvent;
import com.opspilot.service.SlaAlertFailureService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class SlaAlertDeadLetterRecoverer implements MessageRecoverer {

    private final MessageConverter messageConverter;
    private final SlaAlertFailureService failureService;
    private final MessageRecoverer dlqRecoverer;

    public SlaAlertDeadLetterRecoverer(
            MessageConverter messageConverter,
            SlaAlertFailureService failureService,
            @Qualifier("slaAlertDlqRepublishRecoverer") MessageRecoverer dlqRecoverer
    ) {
        this.messageConverter = messageConverter;
        this.failureService = failureService;
        this.dlqRecoverer = dlqRecoverer;
    }

    @Override
    public void recover(Message message, Throwable cause) {
        Object payload = messageConverter.fromMessage(message);
        if (!(payload instanceof SlaAlertEvent event) || event.alertId() == null) {
            log.error("Invalid SLA alert payload exhausted retries; sending to DLQ", cause);
            dlqRecoverer.recover(message, cause);
            return;
        }

        // Confirm the DLQ copy before changing the database. If this publish fails,
        // the listener container requeues the original message.
        dlqRecoverer.recover(message, cause);
        failureService.markFailed(event.alertId(), rootCause(cause));
        log.error("SLA alert exhausted retries and was sent to DLQ. alertId={}",
                event.alertId(), cause);
    }

    private Throwable rootCause(Throwable throwable) {
        Throwable result = throwable;
        while (result.getCause() != null && result.getCause() != result) {
            result = result.getCause();
        }
        return result;
    }
}
