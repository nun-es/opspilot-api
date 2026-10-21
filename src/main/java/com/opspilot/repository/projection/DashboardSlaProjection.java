package com.opspilot.repository.projection;

public interface DashboardSlaProjection {
    Long getFirstResponseCompleted();
    Long getFirstResponseWithinSla();
    Long getResolutionCompleted();
    Long getResolutionWithinSla();
    Long getFirstResponseOverdue();
    Long getResolutionOverdue();
}
