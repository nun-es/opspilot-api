package com.opspilot.repository.projection;

public interface DashboardOverviewProjection {
    Long getTotalTickets();
    Long getActiveTickets();
    Long getAtRiskTickets();
    Long getBreachedTickets();
    Long getResolvedWithSla();
    Long getResolvedWithinSla();
}
