package com.opspilot.service;

import com.opspilot.dto.response.TicketSlaAlertResponse;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.exception.TicketSlaAlertNotFoundException;
import com.opspilot.mapper.TicketSlaAlertMapper;
import com.opspilot.model.TicketSlaAlert;
import com.opspilot.repository.TicketRepository;
import com.opspilot.repository.TicketSlaAlertRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TicketSlaAlertService {

    private final TicketSlaAlertRepository ticketSlaAlertRepository;
    private final TicketRepository ticketRepository;
    private final TicketSlaAlertMapper ticketSlaAlertMapper;

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER') or (hasRole('AGENT') and !#organizationWide)")
    public Page<TicketSlaAlertResponse> findAll(
            UUID tenantId,
            UUID userId,
            boolean organizationWide,
            Pageable pageable
    ) {
        Page<TicketSlaAlert> alerts = organizationWide
                ? ticketSlaAlertRepository.findByTenant_Id(tenantId, pageable)
                : ticketSlaAlertRepository.findAgentAccessible(tenantId, userId, pageable);

        return alerts.map(ticketSlaAlertMapper::toResponse);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER') or (hasRole('AGENT') and !#organizationWide)")
    public TicketSlaAlertResponse findById(
            UUID alertId,
            UUID tenantId,
            UUID userId,
            boolean organizationWide
    ) {
        TicketSlaAlert ticketSlaAlert = (organizationWide
                ? ticketSlaAlertRepository.findByIdAndTenant_Id(alertId, tenantId)
                : ticketSlaAlertRepository.findAgentAccessibleById(alertId, tenantId, userId))
                .orElseThrow(TicketSlaAlertNotFoundException::new);

        return ticketSlaAlertMapper.toResponse(ticketSlaAlert);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER') or (hasRole('AGENT') and !#organizationWide)")
    public Page<TicketSlaAlertResponse> findByTicket(
            UUID ticketId,
            UUID tenantId,
            UUID userId,
            boolean organizationWide,
            Pageable pageable
    ) {
        if (organizationWide) {
            ticketRepository.findByIdAndTenant_Id(ticketId, tenantId)
                    .orElseThrow(TicketNotFoundException::new);
        } else {
            ticketRepository.findAgentAccessibleById(ticketId, tenantId, userId)
                    .orElseThrow(TicketNotFoundException::new);
        }

        return ticketSlaAlertRepository.findByTenant_IdAndTicket_Id(
                tenantId,
                ticketId,
                pageable
        ).map(ticketSlaAlertMapper::toResponse);
    }
}
