package com.opspilot.messaging.consumer;

import com.opspilot.mail.EmailService;
import com.opspilot.messaging.config.RabbitConfig;
import com.opspilot.messaging.event.UserInvitationEvent;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class UserInvitationConsumer {

    private final EmailService emailService;

    public UserInvitationConsumer(EmailService emailService) {
        this.emailService = emailService;
    }

    @RabbitListener(queues = RabbitConfig.USER_INVITATION_QUEUE)
    public void consume(UserInvitationEvent event) {
        System.out.println("CONSUMIDO: " + event.email());
        emailService.sendInvitation(event.email(), event.name(), event.invitationToken());

    }
}
