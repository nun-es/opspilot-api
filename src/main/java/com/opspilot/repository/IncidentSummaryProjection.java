package com.opspilot.repository;

public interface IncidentSummaryProjection {
    long getSuggested();
    long getActive();
    long getResolved();
}
