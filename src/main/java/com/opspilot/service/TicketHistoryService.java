package com.opspilot.service;

import com.opspilot.dto.response.TicketHistoryResponse;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.mapper.TicketHistoryMapper;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketHistory;
import com.opspilot.model.User;
import com.opspilot.repository.TicketHistoryRepository;
import com.opspilot.repository.TicketRepository;
import com.opspilot.security.ticket.TicketAuthorizationPolicy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class TicketHistoryService {

    private final TicketHistoryRepository ticketHistoryRepository;
    private final TicketRepository ticketRepository;
    private final TicketHistoryMapper ticketHistoryMapper;
    private final TicketAuthorizationPolicy ticketAuthorizationPolicy;

    public TicketHistoryService(
            TicketHistoryRepository ticketHistoryRepository,
            TicketRepository ticketRepository,
            TicketHistoryMapper ticketHistoryMapper,
            TicketAuthorizationPolicy ticketAuthorizationPolicy
    ) {
        this.ticketHistoryRepository = ticketHistoryRepository;
        this.ticketRepository = ticketRepository;
        this.ticketHistoryMapper = ticketHistoryMapper;
        this.ticketAuthorizationPolicy = ticketAuthorizationPolicy;
    }

    @Transactional
    public void record(Ticket ticket, User user, String action, String fieldName, String oldValue, String newValue) {
        TicketHistory ticketHistory = TicketHistory.create(ticket, user, action, fieldName, oldValue, newValue);

        ticketHistoryRepository.save(ticketHistory);
    }

    @Transactional(readOnly = true)
    public List<TicketHistoryResponse> findAllByTicket(UUID ticketId, UUID tenantId) {
        Ticket ticket = ticketRepository.findByIdAndTenantId(ticketId, tenantId)
                .orElseThrow(TicketNotFoundException::new);
        ticketAuthorizationPolicy.assertCanView(ticket, tenantId);

        List<TicketHistory> histories = ticketHistoryRepository.findAllByTicketIdAndTenant_IdOrderByCreatedAtAsc(ticketId, tenantId);

        return ticketHistoryMapper.toResponseList(histories);
    }
}
