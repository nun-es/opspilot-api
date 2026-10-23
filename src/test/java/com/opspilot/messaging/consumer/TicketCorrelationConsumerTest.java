package com.opspilot.messaging.consumer;
import com.opspilot.messaging.event.TicketCorrelationRequestedEvent;
import com.opspilot.service.IncidentCorrelationService;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;
class TicketCorrelationConsumerTest {
 @Test void delegatesAndPropagatesFailuresForConfiguredRetry(){IncidentCorrelationService service=mock(IncidentCorrelationService.class);TicketCorrelationConsumer consumer=new TicketCorrelationConsumer(service);TicketCorrelationRequestedEvent event=new TicketCorrelationRequestedEvent(UUID.randomUUID(),UUID.randomUUID());consumer.consume(event);verify(service).process(event.tenantId(),event.ticketId());doThrow(new IllegalStateException("offline")).when(service).process(event.tenantId(),event.ticketId());assertThrows(IllegalStateException.class,()->consumer.consume(event));}
}
