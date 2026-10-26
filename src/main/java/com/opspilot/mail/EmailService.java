package com.opspilot.mail;

import com.opspilot.model.TicketSlaAlert;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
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
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper =
                    new MimeMessageHelper(message, "UTF-8");

            boolean warning = kind.name().endsWith("_WARNING");

            String subject = warning
                    ? "[OpsPilot] SLA próximo do vencimento"
                    : "[OpsPilot] SLA violado - Escalonamento";

            String html = buildSlaAlertHtml(
                    recipientName,
                    ticketId,
                    ticketTitle,
                    kind,
                    dueAt
            );

            helper.setFrom(from);
            helper.setTo(email);
            helper.setSubject(subject);
            helper.setText(html, true);

            mailSender.send(message);

        } catch (MessagingException e) {
            throw new IllegalStateException(
                    "Failed to send SLA alert email", e
            );
        }
    }

    public void sendNotification(String email,String recipientName,String subject,String body,String resourceType,UUID resourceId) {
        try { MimeMessage message=mailSender.createMimeMessage(); MimeMessageHelper helper=new MimeMessageHelper(message,"UTF-8");
            String path="TICKET".equals(resourceType)?"/tickets/":"/incidents/";
            String url=resourceId==null?frontendUrl:UriComponentsBuilder.fromUriString(frontendUrl).path(path+resourceId).build().toUriString();
            helper.setFrom(from);helper.setTo(email);helper.setSubject("[OpsPilot] "+subject);
            helper.setText("<p>Olá, "+HtmlUtils.htmlEscape(recipientName)+".</p><p>"+HtmlUtils.htmlEscape(body)+"</p><p><a href=\""+HtmlUtils.htmlEscape(url)+"\">Abrir no OpsPilot</a></p>",true);mailSender.send(message);
        } catch(MessagingException e){throw new IllegalStateException("Failed to send notification email",e);}
    }

    private String buildSlaAlertHtml(
            String recipientName,
            UUID ticketId,
            String ticketTitle,
            TicketSlaAlert.Kind kind,
            Instant dueAt
    ) {
        boolean warning = kind.name().endsWith("_WARNING");

        String color = warning ? "#b45309" : "#dc2626";
        String background = warning ? "#fffbeb" : "#fef2f2";

        String heading = warning
                ? "SLA próximo do vencimento"
                : "SLA violado";

        String description = warning
                ? "Um ticket está próximo do prazo limite. "
                + "Verifique os detalhes e tome as ações necessárias."
                : "O prazo de atendimento foi ultrapassado. "
                + "Este ticket precisa de atenção.";

        String alertType = switch (kind) {
            case FIRST_RESPONSE_WARNING,
                 FIRST_RESPONSE_BREACH -> "Primeira resposta";

            case RESOLUTION_WARNING,
                 RESOLUTION_BREACH -> "Resolução";
        };

        String formattedDueAt = DateTimeFormatter
                .ofPattern("dd/MM/yyyy 'às' HH:mm")
                .withZone(ZoneId.of("America/Sao_Paulo"))
                .format(dueAt);

        String appUrl = UriComponentsBuilder
                .fromUriString(frontendUrl)
                .build()
                .toUriString();

        return """
                <!DOCTYPE html>
                <html lang="pt-BR">
                <body style="
                    margin: 0;
                    padding: 32px 16px;
                    background-color: #f4f4f5;
                    font-family: Arial, sans-serif;
                ">
                
                    <div style="
                        max-width: 600px;
                        margin: 0 auto;
                        background-color: #ffffff;
                        border-radius: 12px;
                        overflow: hidden;
                    ">
                
                        <div style="
                            padding: 28px 36px;
                            border-bottom: 1px solid #e4e4e7;
                        ">
                            <strong style="
                                color: #18181b;
                                font-size: 20px;
                            ">OpsPilot</strong>
                        </div>
                
                        <div style="padding: 36px;">
                
                            <div style="
                                display: inline-block;
                                background-color: %s;
                                color: %s;
                                padding: 8px 12px;
                                border-radius: 6px;
                                font-size: 12px;
                                font-weight: bold;
                            ">
                                %s
                            </div>
                
                            <h1 style="
                                font-size: 25px;
                                color: #18181b;
                                margin: 24px 0;
                            ">
                                %s
                            </h1>
                
                            <p style="
                                color: #52525b;
                                font-size: 16px;
                            ">
                                Olá, %s!
                            </p>
                
                            <p style="
                                color: #52525b;
                                font-size: 15px;
                                line-height: 1.7;
                            ">
                                %s
                            </p>
                
                            <div style="
                                background-color: #f8fafc;
                                border: 1px solid #e4e4e7;
                                border-radius: 8px;
                                padding: 24px;
                                margin: 28px 0;
                            ">
                
                                <p style="
                                    color: #71717a;
                                    font-size: 12px;
                                    margin: 0 0 8px;
                                ">TICKET</p>
                
                                <h2 style="
                                    font-size: 18px;
                                    color: #18181b;
                                    margin: 0 0 20px;
                                ">%s</h2>
                
                                <p style="
                                    color: #52525b;
                                    font-size: 14px;
                                ">
                                    <strong>Identificador:</strong> %s
                                </p>
                
                                <p style="
                                    color: #52525b;
                                    font-size: 14px;
                                ">
                                    <strong>Tipo de SLA:</strong> %s
                                </p>
                
                                <p style="
                                    color: %s;
                                    font-size: 14px;
                                    font-weight: bold;
                                ">
                                    Prazo limite: %s
                                </p>
                
                                <p style="
                                    color: #71717a;
                                    font-size: 12px;
                                    margin-bottom: 0;
                                ">
                                    Horário de Brasília
                                </p>
                
                            </div>
                
                            <div style="
                                text-align: center;
                                margin: 32px 0;
                            ">
                                <a href="%s" style="
                                    display: inline-block;
                                    background-color: #18181b;
                                    color: #ffffff;
                                    text-decoration: none;
                                    padding: 14px 28px;
                                    border-radius: 8px;
                                    font-weight: bold;
                                    font-size: 14px;
                                ">
                                    Acessar OpsPilot
                                </a>
                            </div>
                
                            <p style="
                                color: #71717a;
                                font-size: 13px;
                                line-height: 1.6;
                            ">
                                Esta é uma notificação automática
                                do sistema de monitoramento de SLA.
                            </p>
                
                        </div>
                
                        <div style="
                            border-top: 1px solid #e4e4e7;
                            padding: 20px;
                            text-align: center;
                        ">
                            <span style="
                                color: #a1a1aa;
                                font-size: 12px;
                            ">OpsPilot • Gestão inteligente de tickets</span>
                        </div>
                
                    </div>
                </body>
                </html>
                """.formatted(
                background,
                color,
                warning ? "ALERTA DE SLA" : "ESCALONAMENTO DE SLA",
                heading,
                HtmlUtils.htmlEscape(recipientName),
                description,
                HtmlUtils.htmlEscape(ticketTitle),
                ticketId,
                alertType,
                color,
                formattedDueAt,
                HtmlUtils.htmlEscape(appUrl)
        );
    }


}
