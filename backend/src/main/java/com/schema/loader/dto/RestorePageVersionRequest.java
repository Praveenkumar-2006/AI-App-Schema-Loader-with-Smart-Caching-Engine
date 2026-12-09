package com.schema.loader.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record RestorePageVersionRequest(
        @NotNull(message = "version is required")
        @Min(value = 1, message = "version must be >= 1")
        Integer version,
        String changeSummary
) {
}
