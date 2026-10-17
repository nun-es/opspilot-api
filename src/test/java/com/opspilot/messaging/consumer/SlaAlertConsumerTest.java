package com.opspilot.messaging.consumer;

import com.opspilot.messaging.event.SlaAlertEvent;
import com.opspilot.service.SlaAlertProcessingService;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class SlaAlertConsumerTest {

    private final SlaAlertProcessingService processingService =
            mock(SlaAlertProcessingService.class);
    private final SlaAlertConsumer consumer = new SlaAlertConsumer(processingService);

    @Test
    void delegatesValidTraceableEvent() {
        UUID alertId = UUID.randomUUID();

        consumer.consume(new SlaAlertEvent(alertId));

        verify(processingService).process(alertId);
    }

    @Test
    void rejectsMissingAlertIdentifier() {
        assertThrows(IllegalArgumentException.class,
                () -> consumer.consume(new SlaAlertEvent(null)));
        verifyNoInteractions(processingService);
    }
}
