package com.schema.loader.dto;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdatePageSchemaRequest(
        @NotBlank(message = "pageName is required")
        @Size(max = 150, message = "pageName must be at most 150 characters")
        String pageName,
        @NotNull(message = "schemaJson is required")
        JsonNode schemaJson,
        @NotNull(message = "version is required")
        @Min(value = 1, message = "version must be >= 1")
        Integer version,
        String changeSummary
) {
}
