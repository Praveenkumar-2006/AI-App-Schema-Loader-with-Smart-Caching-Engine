package com.schema.loader.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record GenerateApplicationRequest(
        @NotBlank(message = "name is required")
        @Size(max = 150, message = "name must be at most 150 characters")
        String name,
        @NotBlank(message = "description is required")
        String description,
        @Size(max = 80, message = "category must be at most 80 characters")
        String category
) {
}
