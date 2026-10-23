package com.opspilot.repository;

import java.time.Instant;
import java.util.UUID;

public interface ActiveSimilarTicketProjection {
    UUID getTicketId();
    UUID getServiceId();
    String getTitle();
    Double getSimilarity();
    Instant getCreatedAt();
}
