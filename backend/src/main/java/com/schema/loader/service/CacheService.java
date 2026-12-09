package com.schema.loader.service;

import com.schema.loader.cache.LRUCache;
import com.schema.loader.dto.CachePagesResponse;
import com.schema.loader.dto.CachePagesResponse.CachePageEntry;
import com.schema.loader.dto.CacheStatsResponse;
import com.schema.loader.model.Page;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class CacheService {

    private final LRUCache<String, Page> lruCache;

    public CacheService(LRUCache<String, Page> lruCache) {
        this.lruCache = lruCache;
    }

    public CacheStatsResponse getStats() {
        return CacheStatsResponse.from(lruCache.getStats());
    }

    public CachePagesResponse getCachedPages() {
        List<Page> ordered = lruCache.getPages();
        int n = ordered.size();
        List<CachePageEntry> entries = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            Page page = ordered.get(i);
            String position;
            if (i == 0) {
                position = "MRU";
            } else if (i == n - 1) {
                position = "LRU";
            } else {
                position = "MID";
            }
            entries.add(new CachePageEntry(page.getPageId(), page.getPageName(), position));
        }
        return new CachePagesResponse(entries);
    }

    public CacheStatsResponse resizeCapacity(int capacity) {
        return CacheStatsResponse.from(lruCache.resize(capacity));
    }
}
