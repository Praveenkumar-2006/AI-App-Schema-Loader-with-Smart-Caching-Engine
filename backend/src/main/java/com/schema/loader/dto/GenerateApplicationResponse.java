package com.schema.loader.dto;

import java.util.List;

public record GenerateApplicationResponse(
        ApplicationSummaryResponse application,
        List<PageSchemaSummaryResponse> pages
) {
}
