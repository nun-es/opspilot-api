package com.opspilot.service;

import com.opspilot.repository.TicketSlaAlertRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SlaMonitoringService {

    private final TicketSlaAlertRepository ticketSlaAlertRepository;

    @Transactional
    public int checkExpiringSlas() {
        return ticketSlaAlertRepository
                .insertEligibleAlerts("WARNING");
    }

    @Transactional
    public int checkBreachedSlas() {
        return ticketSlaAlertRepository
                .insertEligibleAlerts("BREACH");
    }
}
