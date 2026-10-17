package com.opspilot.messaging.event;

import java.util.UUID;

public record SlaAlertEvent(
        UUID alertId
) {
}
