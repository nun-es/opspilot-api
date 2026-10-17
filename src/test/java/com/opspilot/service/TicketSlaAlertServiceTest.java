package com.opspilot.service;

import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.exception.TicketSlaAlertNotFoundException;
import com.opspilot.mapper.TicketSlaAlertMapper;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketSlaAlert;
import com.opspilot.repository.TicketRepository;
import com.opspilot.repository.TicketSlaAlertRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class TicketSlaAlertServiceTest {

    private final TicketSlaAlertRepository alertRepository =
            mock(TicketSlaAlertRepository.class);
    private final TicketRepository ticketRepository = mock(TicketRepository.class);
    private final TicketSlaAlertMapper mapper = mock(TicketSlaAlertMapper.class);
    private final TicketSlaAlertService service = new TicketSlaAlertService(
            alertRepository, ticketRepository, mapper);

    @Test
    void administratorsAndManagersUseOrganizationWideTenantQueries() {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID alertId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        Pageable pageable = Pageable.unpaged();
        TicketSlaAlert alert = mock(TicketSlaAlert.class);
        when(alertRepository.findByTenant_Id(tenantId, pageable))
                .thenReturn(new PageImpl<>(List.of(alert)));
        when(alertRepository.findByIdAndTenant_Id(alertId, tenantId))
                .thenReturn(Optional.of(alert));
        when(ticketRepository.findByIdAndTenant_Id(ticketId, tenantId))
                .thenReturn(Optional.of(mock(Ticket.class)));
        when(alertRepository.findByTenant_IdAndTicket_Id(
                tenantId, ticketId, pageable))
                .thenReturn(new PageImpl<>(List.of(alert)));

        service.findAll(tenantId, userId, true, pageable);
        service.findById(alertId, tenantId, userId, true);
        service.findByTicket(ticketId, tenantId, userId, true, pageable);

        verify(alertRepository).findByTenant_Id(tenantId, pageable);
        verify(alertRepository).findByIdAndTenant_Id(alertId, tenantId);
        verify(alertRepository).findByTenant_IdAndTicket_Id(
                tenantId, ticketId, pageable);
    }

    @Test
    void agentsUseAssignmentScopedQueries() {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID alertId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        Pageable pageable = Pageable.unpaged();
        TicketSlaAlert alert = mock(TicketSlaAlert.class);
        when(alertRepository.findAgentAccessible(tenantId, userId, pageable))
                .thenReturn(new PageImpl<>(List.of(alert)));
        when(alertRepository.findAgentAccessibleById(alertId, tenantId, userId))
                .thenReturn(Optional.of(alert));
        when(ticketRepository.findAgentAccessibleById(ticketId, tenantId, userId))
                .thenReturn(Optional.of(mock(Ticket.class)));
        when(alertRepository.findByTenant_IdAndTicket_Id(tenantId, ticketId, pageable))
                .thenReturn(new PageImpl<>(List.of(alert)));

        service.findAll(tenantId, userId, false, pageable);
        service.findById(alertId, tenantId, userId, false);
        service.findByTicket(ticketId, tenantId, userId, false, pageable);

        verify(alertRepository).findAgentAccessible(tenantId, userId, pageable);
        verify(alertRepository).findAgentAccessibleById(alertId, tenantId, userId);
        verify(ticketRepository).findAgentAccessibleById(ticketId, tenantId, userId);
        verify(alertRepository).findByTenant_IdAndTicket_Id(tenantId, ticketId, pageable);
        verify(alertRepository, never()).findByTenant_Id(any(), any());
        verify(alertRepository, never()).findByIdAndTenant_Id(any(), any());
        verify(ticketRepository, never()).findByIdAndTenant_Id(any(), any());
    }

    @Test
    void doesNotRevealAlertsOrTicketsFromAnotherTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID alertId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        when(alertRepository.findByIdAndTenant_Id(alertId, tenantId))
                .thenReturn(Optional.empty());
        when(ticketRepository.findByIdAndTenant_Id(ticketId, tenantId))
                .thenReturn(Optional.empty());

        assertThrows(TicketSlaAlertNotFoundException.class,
                () -> service.findById(alertId, tenantId, userId, true));
        assertThrows(TicketNotFoundException.class,
                () -> service.findByTicket(ticketId, tenantId, userId, true, Pageable.unpaged()));

        verify(alertRepository, never()).findByTenant_IdAndTicket_Id(
                any(), any(), any());
    }

    @Test
    void agentsReceiveNotFoundOutsideTheirAssignmentScope() {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID alertId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        when(alertRepository.findAgentAccessibleById(alertId, tenantId, userId))
                .thenReturn(Optional.empty());
        when(ticketRepository.findAgentAccessibleById(ticketId, tenantId, userId))
                .thenReturn(Optional.empty());

        assertThrows(TicketSlaAlertNotFoundException.class,
                () -> service.findById(alertId, tenantId, userId, false));
        assertThrows(TicketNotFoundException.class,
                () -> service.findByTicket(ticketId, tenantId, userId, false, Pageable.unpaged()));

        verify(alertRepository, never()).findByTenant_IdAndTicket_Id(any(), any(), any());
    }
}
