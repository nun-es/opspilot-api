package com.opspilot.repository;

public interface TicketSummaryProjection {
    long getTotal();
    long getActive();
    long getUrgent();
}
