package com.schema.loader.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateApplicationRequest(
        @NotBlank(message = "name is required")
        @Size(max = 150, message = "name must be at most 150 characters")
        String name,
        String description,
        @Size(max = 80, message = "category must be at most 80 characters")
        String category
) {
}
