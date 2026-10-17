package com.opspilot.mail;

import com.opspilot.model.TicketSlaAlert;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Instant;
import java.util.UUID;

@Service
public class EmailService {

    private final JavaMailSender mailSender;
    private final String from;
    private final String frontendUrl;

    public EmailService(
            JavaMailSender mailSender,
            @Value("${spring.mail.username}") String from,
            @Value("${app.frontend-url}") String frontendUrl
    ) {
        this.mailSender = mailSender;
        this.from = from;
        this.frontendUrl = frontendUrl;
    }

    public void sendInvitation(
            String email,
            String name,
            String invitationToken
    ) {
        try {
            MimeMessage message = mailSender.createMimeMessage();

            MimeMessageHelper helper =
                    new MimeMessageHelper(message, "UTF-8");

            String activationUrl = UriComponentsBuilder
                    .fromUriString(frontendUrl)
                    .path("/activate")
                    .queryParam("token", invitationToken)
                    .build()
                    .toUriString();

            String html = """
                    <!DOCTYPE html>
                    <html>
                    <body style="
                        margin: 0;
                        padding: 0;
                        background-color: #f4f4f5;
                        font-family: Arial, sans-serif;
                    ">

                        <div style="
                            max-width: 600px;
                            margin: 40px auto;
                            background-color: #ffffff;
                            border-radius: 12px;
                            padding: 40px;
                        ">

                            <h1 style="
                                margin-top: 0;
                                color: #18181b;
                                font-size: 26px;
                            ">
                                Você foi convidado para o OpsPilot
                            </h1>

                            <p style="
                                color: #52525b;
                                font-size: 16px;
                                line-height: 1.6;
                            ">
                                Olá, %s!
                            </p>

                            <p style="
                                color: #52525b;
                                font-size: 16px;
                                line-height: 1.6;
                            ">
                                Você recebeu um convite para fazer parte do OpsPilot.
                                Para ativar sua conta e definir sua senha,
                                clique no botão abaixo.
                            </p>

                            <div style="
                                text-align: center;
                                margin: 32px 0;
                            ">
                                <a href="%s"
                                   style="
                                       display: inline-block;
                                       background-color: #18181b;
                                       color: #ffffff;
                                       text-decoration: none;
                                       padding: 14px 28px;
                                       border-radius: 8px;
                                       font-weight: bold;
                                   ">
                                    Ativar minha conta
                                </a>
                            </div>

                            <p style="
                                color: #71717a;
                                font-size: 14px;
                                line-height: 1.5;
                            ">
                                Se você não esperava receber este convite,
                                pode ignorar este email.
                            </p>

                            <hr style="
                                border: none;
                                border-top: 1px solid #e4e4e7;
                                margin: 30px 0;
                            ">

                            <p style="
                                color: #a1a1aa;
                                font-size: 12px;
                                text-align: center;
                            ">
                                OpsPilot
                            </p>

                        </div>

                    </body>
                    </html>
                    """.formatted(name, activationUrl);

            helper.setFrom(from);
            helper.setTo(email);
            helper.setSubject("Você foi convidado para o OpsPilot");
            helper.setText(html, true);

            mailSender.send(message);

        } catch (MessagingException e) {
            throw new IllegalStateException(
                    "Failed to send invitation email",
                    e
            );
        }
    }


    public void sendSlaAlert(
            String email,
            String recipientName,
            UUID ticketId,
            String ticketTitle,
            TicketSlaAlert.Kind kind,
            Instant dueAt
    ) {
        boolean warning = kind.name().endsWith("_WARNING");

        String subject = warning
                ? "[OpsPilot] SLA próximo do vencimento"
                : "[OpsPilot] SLA violado - Escalonamento";

        String message = """
                Olá, %s!

                %s

                Ticket: %s
                Título: %s
                Tipo de alerta: %s
                Prazo do SLA (UTC): %s

                Acesse o OpsPilot para acompanhar o ticket.

                Equipe OpsPilot
                """.formatted(
                recipientName,
                warning
                        ? "O prazo de um ticket está próximo do vencimento."
                        : "O SLA de um ticket foi violado e requer atenção.",
                ticketId,
                ticketTitle,
                kind.name(),
                dueAt
        );

        SimpleMailMessage mail = new SimpleMailMessage();

        mail.setFrom(from);
        mail.setTo(email);
        mail.setSubject(subject);
        mail.setText(message);

        mailSender.send(mail);
    }

}
