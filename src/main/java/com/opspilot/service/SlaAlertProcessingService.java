package com.opspilot.service;

import com.opspilot.enums.TicketStatus;
import com.opspilot.enums.UserStatus;
import com.opspilot.mail.EmailService;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketSlaAlert;
import com.opspilot.model.User;
import com.opspilot.repository.TicketSlaAlertRepository;
import com.opspilot.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SlaAlertProcessingService {

    private final TicketSlaAlertRepository repository;
    private final UserRepository userRepository;
    private final EmailService emailService;

    @Transactional
    public void process(UUID alertId) {

        TicketSlaAlert alert = repository
                .findForProcessing(alertId)
                .orElse(null);

        if (alert == null ||
                alert.getStatus() != TicketSlaAlert.Status.PENDING) {
            return;
        }

        if (!isValid(alert)) {
            alert.markSkipped();
            return;
        }

        Ticket ticket = alert.getTicket();
        User recipient = currentRecipient(alert, ticket);

        if (recipient == null || recipient.getStatus() != UserStatus.ACTIVE) {
            alert.markSkipped();
            return;
        }

        emailService.sendSlaAlert(
                recipient.getEmail(),
                recipient.getName(),
                ticket.getId(),
                ticket.getTitle(),
                alert.getKind(),
                alert.getDueAt()
        );

        alert.markDelivered(Instant.now());
    }

    private User currentRecipient(TicketSlaAlert alert, Ticket ticket) {
        boolean warning = alert.getKind() == TicketSlaAlert.Kind.FIRST_RESPONSE_WARNING
                || alert.getKind() == TicketSlaAlert.Kind.RESOLUTION_WARNING;
        User assignedUser = ticket.getAssignedUser();
        User current = warning && assignedUser != null
                && assignedUser.getStatus() == UserStatus.ACTIVE
                ? assignedUser
                : userRepository.findSlaEscalationManager(
                        ticket.getTenant().getId()).orElse(null);

        if (current != null && !current.getId().equals(alert.getRecipientUserId())) {
            alert.reassignRecipient(current);
        }

        return current;
    }

    private boolean isValid(TicketSlaAlert alert) {

        Ticket ticket = alert.getTicket();

        if (ticket.getStatus() == TicketStatus.RESOLVED
                || ticket.getStatus() == TicketStatus.CLOSED
                || ticket.getStatus() == TicketStatus.CANCELLED) {
            return false;
        }

        TicketSlaAlert.Kind kind = alert.getKind();

        boolean firstResponse =
                kind == TicketSlaAlert.Kind.FIRST_RESPONSE_WARNING
                        || kind == TicketSlaAlert.Kind.FIRST_RESPONSE_BREACH;

        boolean warning =
                kind == TicketSlaAlert.Kind.FIRST_RESPONSE_WARNING
                        || kind == TicketSlaAlert.Kind.RESOLUTION_WARNING;

        Instant currentDueAt = firstResponse
                ? ticket.getFirstResponseDueAt()
                : ticket.getResolutionDueAt();

        if (!Objects.equals(currentDueAt, alert.getDueAt())) {
            return false;
        }

        if (firstResponse && ticket.getFirstResponseAt() != null) {
            return false;
        }

        if (!firstResponse && ticket.getResolvedAt() != null) {
            return false;
        }

        Instant now = Instant.now();

        return warning
                ? now.isBefore(currentDueAt)
                : !now.isBefore(currentDueAt);
    }
}
