package com.schema.loader.dto;

import java.time.Instant;
import java.util.UUID;

public record ApplicationResponse(
        UUID id,
        String name,
        String description,
        String category,
        long pageCount,
        Instant createdAt,
        Instant updatedAt
) {
}
