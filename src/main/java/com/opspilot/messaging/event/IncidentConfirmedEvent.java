package com.opspilot.messaging.event;import java.util.UUID;public record IncidentConfirmedEvent(UUID tenantId,UUID incidentId){}
