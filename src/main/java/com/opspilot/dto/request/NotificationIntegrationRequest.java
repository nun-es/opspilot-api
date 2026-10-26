package com.opspilot.dto.request;import jakarta.validation.constraints.*;
public record NotificationIntegrationRequest(@NotBlank@Size(max=100)String name,@NotBlank@Pattern(regexp="https://.+")String webhookUrl,boolean enabled,boolean includeSensitiveData){}
