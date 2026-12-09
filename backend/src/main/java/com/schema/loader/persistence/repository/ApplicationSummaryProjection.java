package com.schema.loader.persistence.repository;

import java.time.Instant;
import java.util.UUID;

public interface ApplicationSummaryProjection {

    UUID getId();

    String getName();

    String getDescription();

    String getCategory();

    long getPageCount();

    Instant getLastUpdated();
}
