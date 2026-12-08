package com.schema.loader.cache;

import com.schema.loader.model.Page;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Thread-safe custom LRU cache backed by HashMap + DoublyLinkedList.
 */
public class LRUCache {

    public static final int DEFAULT_CAPACITY = 4;
    public static final int DEFAULT_MAX_CAPACITY = 100;

    private final Map<String, CacheNode> map;
    private final DoublyLinkedList list;
    private final ReentrantLock lock;
    private final int maxCapacity;

    private int capacity;
    private long hits;
    private long misses;
    private long evictions;
    private String lastEvictedPage;

    public LRUCache() {
        this(DEFAULT_CAPACITY, DEFAULT_MAX_CAPACITY);
    }

    public LRUCache(int initialCapacity) {
        this(initialCapacity, DEFAULT_MAX_CAPACITY);
    }

    public LRUCache(int initialCapacity, int maxCapacity) {
        if (maxCapacity < 1) {
            throw new IllegalArgumentException("maxCapacity must be >= 1");
        }
        validateCapacity(initialCapacity, maxCapacity);
        this.maxCapacity = maxCapacity;
        this.capacity = initialCapacity;
        this.map = new HashMap<>();
        this.list = new DoublyLinkedList();
        this.lock = new ReentrantLock();
    }

    public Page get(String key) {
        if (key == null) {
            return null;
        }
        lock.lock();
        try {
            CacheNode node = map.get(key);
            if (node == null) {
                misses++;
                return null;
            }
            hits++;
            list.moveToFirst(node);
            return node.value;
        } finally {
            lock.unlock();
        }
    }

    public void put(String key, Page value) {
        if (key == null || value == null) {
            return;
        }
        lock.lock();
        try {
            CacheNode existing = map.get(key);
            if (existing != null) {
                existing.value = value;
                list.moveToFirst(existing);
                return;
            }

            CacheNode node = new CacheNode(key, value);
            map.put(key, node);
            list.addFirst(node);

            while (map.size() > capacity) {
                evictLruLocked();
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Removes a stale entry if present. Intentional invalidation does NOT count as an eviction.
     */
    public boolean invalidate(String key) {
        if (key == null) {
            return false;
        }
        lock.lock();
        try {
            CacheNode existing = map.remove(key);
            if (existing == null) {
                return false;
            }
            list.remove(existing);
            return true;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Validates and sets new capacity, then evicts LRU entries until size <= capacity.
     */
    public CacheStats resize(int newCapacity) {
        lock.lock();
        try {
            validateCapacity(newCapacity, maxCapacity);
            this.capacity = newCapacity;
            while (map.size() > capacity) {
                evictLruLocked();
            }
            return buildStatsLocked();
        } finally {
            lock.unlock();
        }
    }

    public List<Page> getPages() {
        lock.lock();
        try {
            return list.toList();
        } finally {
            lock.unlock();
        }
    }

    public CacheStats getStats() {
        lock.lock();
        try {
            return buildStatsLocked();
        } finally {
            lock.unlock();
        }
    }

    public void clear() {
        lock.lock();
        try {
            map.clear();
            list.clear();
        } finally {
            lock.unlock();
        }
    }

    int getMapSize() {
        lock.lock();
        try {
            return map.size();
        } finally {
            lock.unlock();
        }
    }

    int getListSize() {
        lock.lock();
        try {
            return list.size();
        } finally {
            lock.unlock();
        }
    }

    private void evictLruLocked() {
        CacheNode evicted = list.removeLast();
        if (evicted != null) {
            map.remove(evicted.key);
            evictions++;
            lastEvictedPage = (evicted.value != null && evicted.value.getPageName() != null)
                    ? evicted.value.getPageName()
                    : evicted.key;
        }
    }

    private CacheStats buildStatsLocked() {
        long totalRequests = hits + misses;
        double hitRatio = 0.0;
        if (totalRequests > 0) {
            hitRatio = BigDecimal.valueOf((double) hits * 100.0 / totalRequests)
                    .setScale(2, RoundingMode.HALF_UP)
                    .doubleValue();
        }
        return new CacheStats(
                capacity,
                map.size(),
                hits,
                misses,
                totalRequests,
                hitRatio,
                evictions,
                lastEvictedPage
        );
    }

    private static void validateCapacity(int capacity, int maxCapacity) {
        if (capacity < 1 || capacity > maxCapacity) {
            throw new IllegalArgumentException(
                    "Cache capacity must be between 1 and " + maxCapacity + ", got " + capacity
            );
        }
    }
}
