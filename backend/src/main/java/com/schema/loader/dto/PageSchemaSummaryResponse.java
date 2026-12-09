package com.schema.loader.dto;

import java.time.Instant;
import java.util.UUID;

public record PageSchemaSummaryResponse(
        UUID id,
        String pageName,
        int pageOrder,
        int version,
        Instant updatedAt
) {
}
