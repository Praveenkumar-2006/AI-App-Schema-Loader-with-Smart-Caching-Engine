package com.schema.loader.cache;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.UUID;

public record CachedPage(
        UUID pageId,
        UUID applicationId,
        String applicationName,
        String pageName,
        int pageOrder,
        int version,
        JsonNode schemaJson
) {
    public CachedPage {
        schemaJson = schemaJson != null ? schemaJson.deepCopy() : null;
    }
}
