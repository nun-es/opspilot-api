package com.opspilot.repository.projection;

import java.util.UUID;

public interface DashboardTeamProjection {
    UUID getTeamId();
    String getTeamName();
    Long getTotalTickets();
    Long getActiveTickets();
    Long getAtRiskTickets();
    Long getBreachedTickets();
    Long getResolutionCompleted();
    Long getResolutionWithinSla();
}
