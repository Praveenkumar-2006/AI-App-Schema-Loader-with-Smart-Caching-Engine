package com.schema.loader.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.UUID;

public record PageSchemaResponse(
        UUID id,
        UUID applicationId,
        String applicationName,
        String pageName,
        int pageOrder,
        int version,
        JsonNode schemaJson
) {
}
