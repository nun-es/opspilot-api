package com.opspilot.service;

import com.opspilot.dto.response.TicketHistoryResponse;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.mapper.TicketHistoryMapper;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketHistory;
import com.opspilot.model.User;
import com.opspilot.repository.TicketHistoryRepository;
import com.opspilot.repository.TicketRepository;
import com.opspilot.security.ticket.TicketAuthorizationPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TicketHistoryServiceTest {

    @Mock
    private TicketHistoryRepository ticketHistoryRepository;
    @Mock
    private TicketRepository ticketRepository;
    @Mock
    private TicketHistoryMapper ticketHistoryMapper;
    @Mock
    private TicketAuthorizationPolicy ticketAuthorizationPolicy;

    private TicketHistoryService ticketHistoryService;

    @BeforeEach
    void setUp() {
        ticketHistoryService = new TicketHistoryService(
                ticketHistoryRepository,
                ticketRepository,
                ticketHistoryMapper,
                ticketAuthorizationPolicy
        );
    }

    @Test
    void shouldRecordTicketChangeWithActor() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        Tenant tenant = mock(Tenant.class);
        Ticket ticket = mock(Ticket.class);
        User actor = mock(User.class);
        when(tenant.getId()).thenReturn(tenantId);
        when(ticket.getTenant()).thenReturn(tenant);
        when(ticket.getId()).thenReturn(ticketId);
        when(actor.getTenant()).thenReturn(tenant);

        ticketHistoryService.record(
                ticket,
                actor,
                "STATUS_CHANGED",
                "status",
                "OPEN",
                "IN_PROGRESS"
        );

        ArgumentCaptor<TicketHistory> captor = ArgumentCaptor.forClass(TicketHistory.class);
        verify(ticketHistoryRepository).save(captor.capture());
        TicketHistory history = captor.getValue();
        assertSame(tenant, history.getTenant());
        assertSame(ticket, history.getTicket());
        assertSame(actor, history.getUser());
        assertEquals("STATUS_CHANGED", history.getAction());
        assertEquals("status", history.getFieldName());
        assertEquals("OPEN", history.getOldValue());
        assertEquals("IN_PROGRESS", history.getNewValue());
    }

    @Test
    void shouldListHistoryOnlyAfterValidatingTicketTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = mock(Ticket.class);
        List<TicketHistory> histories = List.of(mock(TicketHistory.class));
        List<TicketHistoryResponse> expected = List.of(new TicketHistoryResponse(
                UUID.randomUUID(),
                "TICKET_CREATED",
                null,
                null,
                null,
                UUID.randomUUID(),
                "Requester",
                Instant.now()
        ));
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(ticketHistoryRepository.findAllByTicketIdAndTenant_IdOrderByCreatedAtAsc(
                ticketId, tenantId
        )).thenReturn(histories);
        when(ticketHistoryMapper.toResponseList(histories)).thenReturn(expected);

        List<TicketHistoryResponse> actual = ticketHistoryService.findAllByTicket(
                ticketId, tenantId
        );

        assertSame(expected, actual);
        verify(ticketRepository).findByIdAndTenantId(ticketId, tenantId);
        verify(ticketAuthorizationPolicy).assertCanView(ticket, tenantId);
        verify(ticketHistoryRepository).findAllByTicketIdAndTenant_IdOrderByCreatedAtAsc(
                ticketId, tenantId
        );
    }

    @Test
    void shouldHideHistoryWhenTicketIsOutsideRequestedTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.empty());

        assertThrows(
                TicketNotFoundException.class,
                () -> ticketHistoryService.findAllByTicket(ticketId, tenantId)
        );

        verifyNoInteractions(ticketHistoryRepository, ticketHistoryMapper);
    }
}
