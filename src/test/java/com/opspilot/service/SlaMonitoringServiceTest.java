package com.opspilot.service;

import com.opspilot.repository.TicketSlaAlertRepository;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SlaMonitoringServiceTest {

    private final TicketSlaAlertRepository repository =
            mock(TicketSlaAlertRepository.class);
    private final SlaMonitoringService service =
            new SlaMonitoringService(repository);

    @Test
    void createsWarningsAndBreachesInSeparatePasses() {
        when(repository.insertEligibleAlerts("WARNING")).thenReturn(2);
        when(repository.insertEligibleAlerts("BREACH")).thenReturn(1);

        assertEquals(2, service.checkExpiringSlas());
        assertEquals(1, service.checkBreachedSlas());

        verify(repository).insertEligibleAlerts("WARNING");
        verify(repository).insertEligibleAlerts("BREACH");
    }
}
