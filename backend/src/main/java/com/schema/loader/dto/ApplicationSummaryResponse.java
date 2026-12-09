package com.schema.loader.dto;

import java.time.Instant;
import java.util.UUID;

public record ApplicationSummaryResponse(
        UUID id,
        String name,
        String description,
        String category,
        long pageCount,
        Instant lastUpdated
) {
}
