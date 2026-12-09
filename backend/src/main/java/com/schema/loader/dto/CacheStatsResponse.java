package com.schema.loader.dto;

import com.schema.loader.cache.CacheStats;

public record CacheStatsResponse(
        int capacity,
        int maxCapacity,
        int currentSize,
        long hits,
        long misses,
        long totalRequests,
        double hitRatio,
        long evictions,
        String lastEvictedPage
) {
    public static CacheStatsResponse from(CacheStats stats) {
        return new CacheStatsResponse(
                stats.capacity(),
                stats.maxCapacity(),
                stats.currentSize(),
                stats.hits(),
                stats.misses(),
                stats.totalRequests(),
                stats.hitRatio(),
                stats.evictions(),
                stats.lastEvictedPage()
        );
    }
}
