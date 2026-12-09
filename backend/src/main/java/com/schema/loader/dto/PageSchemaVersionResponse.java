package com.schema.loader.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

public record PageSchemaVersionResponse(
        UUID id,
        UUID schemaId,
        int versionNumber,
        String pageName,
        JsonNode schemaSnapshot,
        String changeSummary,
        Instant createdAt
) {
}
