package com.opspilot.messaging.consumer;

import com.opspilot.mail.EmailService;
import com.opspilot.messaging.event.UserInvitationEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class UserInvitationConsumerTest {

    @Mock
    private EmailService emailService;

    @InjectMocks
    private UserInvitationConsumer consumer;

    @Test
    void shouldSendInvitationEmailWithEventData() {
        UserInvitationEvent event = event();

        consumer.consume(event);

        verify(emailService).sendInvitation(event.email(), event.name(), event.invitationToken());
    }

    @Test
    void shouldPropagateEmailFailureForRabbitListenerErrorHandling() {
        UserInvitationEvent event = event();
        doThrow(new IllegalStateException("mail unavailable"))
                .when(emailService).sendInvitation(event.email(), event.name(), event.invitationToken());

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> consumer.consume(event)
        );

        assertEquals("mail unavailable", exception.getMessage());
    }

    private UserInvitationEvent event() {
        return new UserInvitationEvent(
                UUID.randomUUID(),
                "Invited User",
                "invited@opspilot.com",
                "invitation-token"
        );
    }
}
