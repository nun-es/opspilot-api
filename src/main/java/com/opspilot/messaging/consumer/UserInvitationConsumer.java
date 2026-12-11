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

    @RabbitListener(
            queues = RabbitConfig.USER_INVITATION_QUEUE,
            containerFactory = "userInvitationListenerContainerFactory"
    )
    public void consume(UserInvitationEvent event) {
        emailService.sendInvitation(event.email(), event.name(), event.invitationToken());
    }
}
