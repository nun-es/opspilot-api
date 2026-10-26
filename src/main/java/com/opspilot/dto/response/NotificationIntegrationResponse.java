package com.opspilot.dto.response;import java.util.UUID;
public record NotificationIntegrationResponse(UUID id,String name,String channel,String webhookUrl,boolean enabled,boolean includeSensitiveData){}
