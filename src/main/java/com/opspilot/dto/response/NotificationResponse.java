package com.opspilot.dto.response;import com.opspilot.enums.NotificationEventType;import java.time.Instant;import java.util.UUID;
public record NotificationResponse(UUID id,NotificationEventType eventType,String title,String body,String resourceType,UUID resourceId,Instant readAt,Instant createdAt){}
