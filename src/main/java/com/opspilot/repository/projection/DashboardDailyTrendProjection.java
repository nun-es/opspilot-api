package com.opspilot.repository.projection;

public interface DashboardDailyTrendProjection {
    String getDay();
    Long getCreatedTickets();
    Long getResolvedTickets();
}
