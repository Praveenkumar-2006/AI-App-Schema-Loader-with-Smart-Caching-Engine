package com.schema.loader.persistence.repository;

import java.time.Instant;
import java.util.UUID;

public interface PageSchemaSummaryProjection {

    UUID getId();

    String getPageName();

    Integer getPageOrder();

    Integer getVersion();

    Instant getUpdatedAt();
}
