package com.schema.loader.service;

import com.schema.loader.cache.CachedPage;
import com.schema.loader.cache.LRUCache;
import com.schema.loader.dto.CachePagesResponse;
import com.schema.loader.dto.CachePagesResponse.CachePageEntry;
import com.schema.loader.dto.CacheStatsResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class CacheService {

    private final LRUCache<UUID, CachedPage> pageSchemaCache;

    public CacheService(@Qualifier("pageSchemaCache") LRUCache<UUID, CachedPage> pageSchemaCache) {
        this.pageSchemaCache = pageSchemaCache;
    }

    public CacheStatsResponse getStats() {
        return CacheStatsResponse.from(pageSchemaCache.getStats());
    }

    public CachePagesResponse getCachedPages() {
        List<CachedPage> ordered = pageSchemaCache.getPages();
        int n = ordered.size();
        List<CachePageEntry> entries = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            CachedPage page = ordered.get(i);
            String position;
            if (i == 0) {
                position = "MRU";
            } else if (i == n - 1) {
                position = "LRU";
            } else {
                position = "MID";
            }
            entries.add(new CachePageEntry(
                    page.pageId().toString(),
                    page.applicationName(),
                    page.pageName(),
                    position
            ));
        }
        return new CachePagesResponse(entries);
    }

    public CacheStatsResponse resizeCapacity(int capacity) {
        return CacheStatsResponse.from(pageSchemaCache.resize(capacity));
    }
}
