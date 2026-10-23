package com.opspilot.dto.request;
import com.opspilot.enums.IncidentStatus;
import jakarta.validation.constraints.NotNull;
public record IncidentStatusRequest(@NotNull IncidentStatus status) {}
