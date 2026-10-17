package com.opspilot.service;

import com.opspilot.enums.TicketStatus;
import com.opspilot.enums.UserStatus;
import com.opspilot.mail.EmailService;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketSlaAlert;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import com.opspilot.repository.TicketSlaAlertRepository;
import com.opspilot.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class SlaAlertProcessingServiceTest {

    private final TicketSlaAlertRepository repository =
            mock(TicketSlaAlertRepository.class);
    private final EmailService emailService = mock(EmailService.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final SlaAlertProcessingService service =
            new SlaAlertProcessingService(repository, userRepository, emailService);

    private UUID alertId;
    private TicketSlaAlert alert;
    private Ticket ticket;
    private User recipient;
    private Instant dueAt;
    private UUID tenantId;

    @BeforeEach
    void setUp() {
        alertId = UUID.randomUUID();
        alert = mock(TicketSlaAlert.class);
        ticket = mock(Ticket.class);
        recipient = activeUser("owner@example.com");
        UUID recipientId = recipient.getId();
        tenantId = UUID.randomUUID();
        Tenant tenant = mock(Tenant.class);
        when(tenant.getId()).thenReturn(tenantId);
        dueAt = Instant.now().plusSeconds(300);

        when(repository.findForProcessing(alertId)).thenReturn(Optional.of(alert));
        when(alert.getStatus()).thenReturn(TicketSlaAlert.Status.PENDING);
        when(alert.getTicket()).thenReturn(ticket);
        when(alert.getRecipientUser()).thenReturn(recipient);
        when(alert.getRecipientUserId()).thenReturn(recipientId);
        when(alert.getKind()).thenReturn(TicketSlaAlert.Kind.FIRST_RESPONSE_WARNING);
        when(alert.getDueAt()).thenReturn(dueAt);
        when(ticket.getStatus()).thenReturn(TicketStatus.IN_PROGRESS);
        when(ticket.getTenant()).thenReturn(tenant);
        when(ticket.getAssignedUser()).thenReturn(recipient);
        when(ticket.getFirstResponseDueAt()).thenReturn(dueAt);
        when(ticket.getId()).thenReturn(UUID.randomUUID());
        when(ticket.getTitle()).thenReturn("Database unavailable");
    }

    @Test
    void sendsValidWarningAndMarksItDelivered() {
        service.process(alertId);

        verify(emailService).sendSlaAlert(
                recipient.getEmail(), recipient.getName(), ticket.getId(),
                ticket.getTitle(), TicketSlaAlert.Kind.FIRST_RESPONSE_WARNING,
                dueAt
        );
        verify(alert).markDelivered(any(Instant.class));
    }

    @Test
    void skipsAlertWhenTicketWasFinalizedOrDeadlineChanged() {
        when(ticket.getStatus()).thenReturn(TicketStatus.RESOLVED);
        service.process(alertId);
        verify(alert).markSkipped();
        verifyNoInteractions(emailService);

        reset(alert, emailService);
        when(repository.findForProcessing(alertId)).thenReturn(Optional.of(alert));
        when(alert.getStatus()).thenReturn(TicketSlaAlert.Status.PENDING);
        when(alert.getTicket()).thenReturn(ticket);
        when(alert.getRecipientUser()).thenReturn(recipient);
        when(alert.getKind()).thenReturn(TicketSlaAlert.Kind.RESOLUTION_BREACH);
        when(alert.getDueAt()).thenReturn(dueAt.minusSeconds(600));
        when(ticket.getStatus()).thenReturn(TicketStatus.IN_PROGRESS);
        when(ticket.getResolutionDueAt()).thenReturn(dueAt);

        service.process(alertId);
        verify(alert).markSkipped();
        verifyNoInteractions(emailService);
    }

    @Test
    void duplicateDeliveryDoesNothingAfterTerminalState() {
        when(alert.getStatus()).thenReturn(TicketSlaAlert.Status.DELIVERED);

        service.process(alertId);

        verifyNoInteractions(emailService);
        verify(alert, never()).markDelivered(any());
    }

    @Test
    void warningUsesCurrentAssigneeWhenAssignmentChanged() {
        User newAssignee = activeUser("new-owner@example.com");
        when(ticket.getAssignedUser()).thenReturn(newAssignee);

        service.process(alertId);

        verify(alert).reassignRecipient(newAssignee);
        verify(emailService).sendSlaAlert(
                newAssignee.getEmail(), newAssignee.getName(), ticket.getId(),
                ticket.getTitle(), TicketSlaAlert.Kind.FIRST_RESPONSE_WARNING,
                dueAt
        );
    }

    @Test
    void breachUsesCurrentTenantManager() {
        User manager = activeUser("manager@example.com");
        Instant breachedAt = Instant.now().minusSeconds(30);
        when(alert.getKind()).thenReturn(TicketSlaAlert.Kind.RESOLUTION_BREACH);
        when(alert.getDueAt()).thenReturn(breachedAt);
        when(ticket.getResolutionDueAt()).thenReturn(breachedAt);
        when(userRepository.findSlaEscalationManager(tenantId))
                .thenReturn(Optional.of(manager));

        service.process(alertId);

        verify(alert).reassignRecipient(manager);
        verify(emailService).sendSlaAlert(
                manager.getEmail(), manager.getName(), ticket.getId(),
                ticket.getTitle(), TicketSlaAlert.Kind.RESOLUTION_BREACH,
                breachedAt
        );
    }

    @Test
    void smtpFailureLeavesAlertPendingForRetry() {
        doThrow(new MailSendException("smtp unavailable"))
                .when(emailService).sendSlaAlert(anyString(), anyString(),
                        any(), anyString(), any(), any());

        assertThrows(MailSendException.class, () -> service.process(alertId));

        verify(alert, never()).markDelivered(any());
        verify(alert, never()).markSkipped();
    }

    private User activeUser(String email) {
        User user = mock(User.class);
        when(user.getId()).thenReturn(UUID.randomUUID());
        when(user.getName()).thenReturn("SLA recipient");
        when(user.getEmail()).thenReturn(email);
        when(user.getStatus()).thenReturn(UserStatus.ACTIVE);
        return user;
    }
}
