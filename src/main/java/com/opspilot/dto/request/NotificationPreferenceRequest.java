package com.opspilot.dto.request;import com.opspilot.enums.NotificationEventType;import jakarta.validation.constraints.NotNull;
public record NotificationPreferenceRequest(@NotNull NotificationEventType eventType,boolean emailEnabled,boolean inAppEnabled,boolean externalEnabled){}
