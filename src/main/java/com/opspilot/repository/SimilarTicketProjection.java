package com.opspilot.repository;

import java.util.UUID;

public interface SimilarTicketProjection {

    UUID getTicketId();

    String getTitle();

    String getDescription();

    String getResolutionDescription();

    Double getSimilarity();
}
