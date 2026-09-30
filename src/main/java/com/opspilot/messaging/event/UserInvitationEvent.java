package com.opspilot.messaging.event;

import java.util.UUID;

public record UserInvitationEvent(UUID userId, String name, String email, String invitationToken) {
}
