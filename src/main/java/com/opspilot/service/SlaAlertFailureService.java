package com.opspilot.service;

import com.opspilot.model.TicketSlaAlert;
import com.opspilot.repository.TicketSlaAlertRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class SlaAlertFailureService {

    private final TicketSlaAlertRepository repository;

    @Transactional
    public void markFailed(UUID alertId, Throwable cause) {
        repository.findForProcessing(alertId)
                .ifPresent(alert -> alert.markFailed(
                        Instant.now(),
                        rootMessage(cause)
                ));
    }

    private String rootMessage(Throwable cause) {
        Throwable current = cause;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return current.getClass().getSimpleName()
                + (message == null ? "" : ": " + message);
    }
}
