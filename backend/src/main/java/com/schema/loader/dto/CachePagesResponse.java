package com.schema.loader.dto;

import java.util.List;

public record CachePagesResponse(List<CachePageEntry> pages) {

    public record CachePageEntry(
            String pageId,
            String applicationName,
            String pageName,
            String position
    ) {
    }
}
