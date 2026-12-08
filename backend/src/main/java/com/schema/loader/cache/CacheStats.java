package com.schema.loader.cache;

public record CacheStats(
        int capacity,
        int currentSize,
        long hits,
        long misses,
        long totalRequests,
        double hitRatio,
        long evictions,
        String lastEvictedPage
) {
}
