package com.schema.loader.persistence.repository;

import java.time.Instant;
import java.util.UUID;

public interface PageSchemaVersionSummaryProjection {

    UUID getId();

    Integer getVersionNumber();

    String getPageName();

    String getChangeSummary();

    Instant getCreatedAt();
}
