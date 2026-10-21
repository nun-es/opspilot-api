package com.opspilot.mail;

import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import com.opspilot.model.TicketSlaAlert;

import java.util.Properties;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmailServiceTest {

    @Mock
    private JavaMailSender mailSender;

    private MimeMessage message;
    private EmailService emailService;

    @BeforeEach
    void setUp() {
        message = new MimeMessage(Session.getInstance(new Properties()));
        emailService = new EmailService(mailSender, "no-reply@opspilot.com", "https://app.opspilot.com/");
        lenient().when(mailSender.createMimeMessage()).thenReturn(message);
    }

    @Test
    void shouldBuildAndSendHtmlInvitationWithActivationToken() throws Exception {
        emailService.sendInvitation("invited@example.com", "Maria", "safe_token-123");
        message.saveChanges();

        verify(mailSender).send(message);
        assertEquals("no-reply@opspilot.com", message.getFrom()[0].toString());
        assertEquals("invited@example.com", message.getRecipients(Message.RecipientType.TO)[0].toString());
        assertEquals("Você foi convidado para o OpsPilot", message.getSubject());
        assertTrue(message.getContentType().startsWith("text/html"));
        String html = (String) message.getContent();
        assertTrue(html.contains("Olá, Maria!"));
        assertTrue(html.contains("https://app.opspilot.com/activate?token=safe_token-123"));
    }

    @Test
    void shouldPropagateMailTransportFailure() {
        doThrow(new MailSendException("smtp unavailable"))
                .when(mailSender).send(message);

        MailSendException exception = assertThrows(
                MailSendException.class,
                () -> emailService.sendInvitation("invited@example.com", "Maria", "token")
        );

        assertEquals("smtp unavailable", exception.getMessage());
    }

    @Test
    void shouldBuildHtmlSlaAlertWithoutSendingRealEmail() throws Exception {
        UUID ticketId = UUID.randomUUID();
        emailService.sendSlaAlert(
                "owner@example.com", "Owner", ticketId,
                "Database unavailable", TicketSlaAlert.Kind.RESOLUTION_BREACH,
                Instant.parse("2026-10-17T15:00:00Z")
        );
        message.saveChanges();

        verify(mailSender).send(message);
        assertEquals("owner@example.com", message.getRecipients(Message.RecipientType.TO)[0].toString());
        assertEquals("[OpsPilot] SLA violado - Escalonamento", message.getSubject());
        assertTrue(message.getContentType().startsWith("text/html"));
        String html = (String) message.getContent();
        assertTrue(html.contains(ticketId.toString()));
        assertTrue(html.contains("Database unavailable"));
        assertTrue(html.contains("Resolução"));
        assertTrue(html.contains("17/10/2026 às 12:00"));
    }
}
