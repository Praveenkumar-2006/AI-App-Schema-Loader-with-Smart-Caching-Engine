package com.schema.loader.dto;

import java.time.Instant;
import java.util.UUID;

public record RestorePageVersionResponse(
        UUID id,
        String pageName,
        int pageOrder,
        int version,
        Instant updatedAt,
        int restoredFromVersion,
        int previousVersion
) {
}
