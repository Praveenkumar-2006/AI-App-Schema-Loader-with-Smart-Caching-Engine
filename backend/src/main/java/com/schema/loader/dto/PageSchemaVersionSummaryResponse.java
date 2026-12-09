package com.schema.loader.dto;

import java.time.Instant;
import java.util.UUID;

public record PageSchemaVersionSummaryResponse(
        UUID id,
        int versionNumber,
        String pageName,
        String changeSummary,
        Instant createdAt
) {
}
