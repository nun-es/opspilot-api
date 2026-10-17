package com.opspilot.service;

import com.opspilot.model.TicketSlaAlert;
import com.opspilot.repository.TicketSlaAlertRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

class SlaAlertFailureServiceTest {

    @Test
    void storesTerminalStatusAndRootFailureForTraceability() {
        TicketSlaAlertRepository repository = mock(TicketSlaAlertRepository.class);
        TicketSlaAlert alert = mock(TicketSlaAlert.class);
        UUID alertId = UUID.randomUUID();
        when(repository.findForProcessing(alertId)).thenReturn(Optional.of(alert));
        RuntimeException failure = new RuntimeException("wrapper",
                new IllegalStateException("smtp connection refused"));

        new SlaAlertFailureService(repository).markFailed(alertId, failure);

        verify(alert).markFailed(any(Instant.class), argThat(reason ->
                reason.equals("IllegalStateException: smtp connection refused")));
    }
}
