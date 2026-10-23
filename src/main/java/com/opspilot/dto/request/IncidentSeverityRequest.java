package com.opspilot.dto.request;
import com.opspilot.enums.IncidentSeverity;
import jakarta.validation.constraints.NotNull;
public record IncidentSeverityRequest(@NotNull IncidentSeverity severity) {}
