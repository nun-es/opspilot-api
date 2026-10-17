package com.opspilot.messaging.recovery;

import com.opspilot.messaging.event.SlaAlertEvent;
import com.opspilot.service.SlaAlertFailureService;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.support.converter.MessageConverter;

import java.util.UUID;

import static org.mockito.Mockito.*;

class SlaAlertDeadLetterRecovererTest {

    @Test
    void confirmsDeadLetterBeforeMarkingAlertFailed() {
        MessageConverter converter = mock(MessageConverter.class);
        SlaAlertFailureService failureService = mock(SlaAlertFailureService.class);
        MessageRecoverer dlq = mock(MessageRecoverer.class);
        Message message = new Message("event".getBytes());
        RuntimeException failure = new RuntimeException("smtp unavailable");
        SlaAlertEvent event = new SlaAlertEvent(UUID.randomUUID());
        when(converter.fromMessage(message)).thenReturn(event);

        new SlaAlertDeadLetterRecoverer(converter, failureService, dlq)
                .recover(message, failure);

        var order = inOrder(dlq, failureService);
        order.verify(dlq).recover(message, failure);
        order.verify(failureService).markFailed(event.alertId(), failure);
    }

    @Test
    void dlqFailureDoesNotMarkDatabaseFailed() {
        MessageConverter converter = mock(MessageConverter.class);
        SlaAlertFailureService failureService = mock(SlaAlertFailureService.class);
        MessageRecoverer dlq = mock(MessageRecoverer.class);
        Message message = new Message("event".getBytes());
        RuntimeException failure = new RuntimeException("smtp unavailable");
        when(converter.fromMessage(message)).thenReturn(
                new SlaAlertEvent(UUID.randomUUID()));
        doThrow(new RuntimeException("rabbit unavailable"))
                .when(dlq).recover(message, failure);

        org.junit.jupiter.api.Assertions.assertThrows(RuntimeException.class,
                () -> new SlaAlertDeadLetterRecoverer(
                        converter, failureService, dlq).recover(message, failure));

        verifyNoInteractions(failureService);
    }
}
